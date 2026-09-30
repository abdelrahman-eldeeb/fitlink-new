package com.example.fitlink.penalty.service;

import jakarta.validation.Valid;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.penalty.dto.PenaltyAppealDtos.PenaltyAppealResponse;
import com.example.fitlink.penalty.dto.PenaltyAppealDtos.RespondPenaltyAppealRequest;
import com.example.fitlink.penalty.dto.PenaltyAppealDtos.SubmitPenaltyAppealRequest;
import com.example.fitlink.penalty.model.PenaltyAppeal;
import com.example.fitlink.penalty.model.PenaltyAppealStatus;
import com.example.fitlink.penalty.model.PenaltyCharge;
import com.example.fitlink.penalty.repository.PenaltyAppealRepository;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.file.model.FilePurpose;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** US-65 — a penalized user appeals a single PenaltyCharge; an admin can
 *  approve (crediting the disputed amount back to whichever party was
 *  debited, using payerType to know which) or reject it. */
@Service
@RequiredArgsConstructor
class PenaltyAppealServiceImpl implements PenaltyAppealService {

    private final PenaltyAppealRepository penaltyAppealRepository;
    private final com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;
    private final PenaltyChargeRepository penaltyChargeRepository;
    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final NotificationService notificationService;
    private final com.example.fitlink.file.service.FileStorageService files;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    @Override
    @Transactional
    public PenaltyAppealResponse submit(Long penaltyChargeId, SubmitPenaltyAppealRequest request) {
        PenaltyCharge charge = findCharge(penaltyChargeId);
        // The appellant is the signed-in account; a body user id that disagrees
        // is refused (audit 2026-09-18, FL-42 — it used to be taken on trust).
        Long userId = sessionOwnership.requireOwnUserId(request.userId());
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (!isPayer(charge, user)) {
            throw new ConflictException("You are not the party charged for this penalty.");
        }
        if (netOwed(charge).compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConflictException("This penalty has already been fully waived.");
        }
        // Paying settles it. An appeal approved afterwards would have to reverse
        // money that has already changed hands, and the appeal flow only knows
        // how to write off what is still outstanding.
        if (Boolean.TRUE.equals(charge.getPaid())) {
            throw new ConflictException(
                    "This penalty has already been paid, so it can't be appealed. "
                    + "Contact support if you think you were charged in error.");
        }
        if (penaltyAppealRepository.findPendingByChargeId(penaltyChargeId).isPresent()) {
            throw new ConflictException("An appeal for this penalty is already pending review.");
        }

        PenaltyAppeal appeal = penaltyAppealRepository.save(PenaltyAppeal.builder()
                .penaltyCharge(charge)
                .submittedBy(user)
                .reason(request.reason())
                .evidenceFile(request.evidence() == null || request.evidence().isBlank() ? null
                        : files.store(request.evidence(), FilePurpose.PENALTY_EVIDENCE, user.getId()))
                .status(PenaltyAppealStatus.PENDING)
                .build());
        return toResponse(appeal);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyAppealResponse> listForCharge(Long penaltyChargeId) {
        return penaltyAppealRepository.findByChargeId(penaltyChargeId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyAppealResponse> listPending() {
        return penaltyAppealRepository.findByStatusOrderBySubmittedAtAsc(PenaltyAppealStatus.PENDING).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public PenaltyAppealResponse respond(Long appealId, RespondPenaltyAppealRequest request) {
        PenaltyAppeal appeal = penaltyAppealRepository.findById(appealId)
                .orElseThrow(() -> new ResourceNotFoundException("Appeal not found: " + appealId));
        if (appeal.getStatus() != PenaltyAppealStatus.PENDING) {
            throw new ConflictException("This appeal has already been reviewed.");
        }

        PenaltyAppealStatus decision = PenaltyAppealStatus.valueOf(request.decision().toUpperCase());
        appeal.setStatus(decision);
        appeal.setAdminNotes(request.adminNotes());
        appeal.setRespondedAt(LocalDateTime.now());

        if (decision == PenaltyAppealStatus.APPROVED) {
            PenaltyCharge charge = appeal.getPenaltyCharge();
            BigDecimal owed = netOwed(charge);
            BigDecimal reversal = request.reversalAmount() != null ? request.reversalAmount() : owed;
            if (reversal.compareTo(BigDecimal.ZERO) <= 0 || reversal.compareTo(owed) > 0) {
                throw new ConflictException("Reversal amount must be between 0 and the amount still owed (" + owed + ").");
            }

            charge.setReversedAmount(charge.getReversedAmount().add(reversal));
            penaltyChargeRepository.save(charge);
            creditBack(charge, reversal);

            appeal.setReversedAmount(reversal);
            notificationService.notify(appeal.getSubmittedBy().getId(), "Penalty appeal approved",
                    "Your appeal was approved. EGP " + reversal + " was credited back to your account.",
                "appeal.approved", java.util.Map.of("amount", String.valueOf(reversal)));
        } else {
            notificationService.notify(appeal.getSubmittedBy().getId(), "Penalty appeal rejected",
                    "Your penalty appeal was reviewed and rejected."
                            + (request.adminNotes() != null ? " Reason: " + request.adminNotes() : ""),
                "appeal.rejected", java.util.Map.of("notes", String.valueOf(request.adminNotes())));
        }

        PenaltyAppeal saved = penaltyAppealRepository.save(appeal);
        return toResponse(saved);
    }

    /** Every arm moves a balance by a delta, so every arm goes through the one
     *  primitive that does that in the database — see §0.2a 2. */
    private void creditBack(PenaltyCharge charge, BigDecimal amount) {
        switch (charge.getPayerType()) {
            case CLIENT -> {
                ClientProfile client = charge.getClient();
                earningsCreditService.moveClient(client, amount);

                // A late-cancellation fee was credited to the counterparty when it
                // was charged, so reversing it has to take that compensation back
                // out — otherwise the refund would mint money. On a CLIENT charge
                // the coach/gym here is the beneficiary, never the payer.
                if (charge.getCoach() != null) {
                    CoachProfile beneficiary = charge.getCoach();
                    earningsCreditService.moveCoach(beneficiary, amount.negate());
                    // Money leaving a balance with no explanation is the one
                    // change nobody should have to discover for themselves.
                    notificationService.notify(beneficiary.getUser().getId(),
                            "Compensation reversed",
                            "A late-cancellation fee you were compensated for was appealed "
                                    + "successfully, so " + amount + " has been taken back out "
                                    + "of your credit.",
                "appeal.compensationReversed", java.util.Map.of("amount", String.valueOf(amount)));
                }
                if (charge.getGym() != null) {
                    Gym beneficiary = charge.getGym();
                    earningsCreditService.moveGym(beneficiary, amount.negate());
                    notificationService.notify(beneficiary.getManager().getId(),
                            "Compensation reversed",
                            "A late-cancellation fee you were compensated for was appealed "
                                    + "successfully, so " + amount + " has been taken back out "
                                    + "of your credit.",
                "appeal.compensationReversed", java.util.Map.of("amount", String.valueOf(amount)));
                }
            }
            case COACH -> {
                CoachProfile coach = charge.getCoach();
                earningsCreditService.moveCoach(coach, amount);
            }
            case GYM -> {
                Gym gym = charge.getGym();
                earningsCreditService.moveGym(gym, amount);
            }
        }
    }

    private boolean isPayer(PenaltyCharge charge, User user) {
        return switch (charge.getPayerType()) {
            case CLIENT -> charge.getClient() != null && charge.getClient().getUser().getId().equals(user.getId());
            case COACH -> charge.getCoach() != null && charge.getCoach().getUser().getId().equals(user.getId());
            case GYM -> charge.getGym() != null && charge.getGym().getManager().getId().equals(user.getId());
        };
    }

    private BigDecimal netOwed(PenaltyCharge charge) {
        return charge.getAmount().subtract(charge.getReversedAmount());
    }

    private PenaltyCharge findCharge(Long id) {
        return penaltyChargeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Penalty charge not found: " + id));
    }

    private PenaltyAppealResponse toResponse(PenaltyAppeal a) {
        PenaltyCharge c = a.getPenaltyCharge();
        return new PenaltyAppealResponse(
                a.getId(),
                c.getId(),
                c.getAmount(),
                c.getReversedAmount(),
                c.getPayerType().name(),
                c.getClassSchedule() != null ? c.getClassSchedule().getClassName() : null,
                c.getBooking() != null ? c.getBooking().getId() : null,
                a.getSubmittedBy().getId(),
                a.getSubmittedBy().getFullName(),
                a.getReason(),
                files.urlOrInline(a.getEvidenceFile(), a.getEvidence()),
                a.getStatus().name(),
                a.getAdminNotes(),
                a.getReversedAmount(),
                a.getSubmittedAt(),
                a.getRespondedAt()
        );
    }
}

@RestController
@RequiredArgsConstructor
class PenaltyAppealController {

    private final PenaltyAppealService penaltyAppealService;

    @PostMapping("/api/penalty-charges/{chargeId}/appeals")
    public ResponseEntity<PenaltyAppealResponse> submit(
            @PathVariable Long chargeId, @Valid @RequestBody SubmitPenaltyAppealRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(penaltyAppealService.submit(chargeId, request));
    }

    @GetMapping("/api/penalty-charges/{chargeId}/appeals")
    public ResponseEntity<List<PenaltyAppealResponse>> listForCharge(@PathVariable Long chargeId) {
        return ResponseEntity.ok(penaltyAppealService.listForCharge(chargeId));
    }

    @GetMapping("/api/admin/penalty-appeals")
    public ResponseEntity<List<PenaltyAppealResponse>> listPending() {
        return ResponseEntity.ok(penaltyAppealService.listPending());
    }

    @PatchMapping("/api/admin/penalty-appeals/{appealId}/respond")
    public ResponseEntity<PenaltyAppealResponse> respond(
            @PathVariable Long appealId, @Valid @RequestBody RespondPenaltyAppealRequest request) {
        return ResponseEntity.ok(penaltyAppealService.respond(appealId, request));
    }
}
