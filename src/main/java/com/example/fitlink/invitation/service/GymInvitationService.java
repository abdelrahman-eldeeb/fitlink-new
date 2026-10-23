package com.example.fitlink.invitation.service;

import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.model.GymPosition;
import com.example.fitlink.gym.repository.GymPositionRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.invitation.dto.InvitationDtos.*;
import com.example.fitlink.invitation.model.GymInvitation;
import com.example.fitlink.invitation.model.InvitationStatus;
import com.example.fitlink.invitation.repository.GymInvitationRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GymInvitationService {

    private final GymInvitationRepository invitationRepo;
    private final GymRepository gymRepo;
    private final CoachProfileRepository coachProfileRepo;
    private final GymPositionRepository gymPositionRepo;
    private final NotificationService notificationService;

    @Transactional
    public InvitationResponse send(Long gymId, SendInvitationRequest req) {
        Gym gym = gymRepo.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        CoachProfile coach = coachProfileRepo.findById(req.coachProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + req.coachProfileId()));

        if (coach.getAffiliatedGym() != null) {
            throw new ConflictException("This coach is already affiliated with a gym.");
        }
        if (Boolean.TRUE.equals(coach.getBlockJobOffers())) {
            throw new ConflictException("This coach is not accepting job offers right now.");
        }

        GymPosition position = req.positionId() == null ? null
                : gymPositionRepo.findById(req.positionId())
                .orElseThrow(() -> new ResourceNotFoundException("Position not found: " + req.positionId()));
        // Another gym's vacancy is not this gym's to offer (security audit
        // 2026-10-22, SA-05). Same answer as an unknown id.
        if (position != null && !position.getGym().getId().equals(gymId)) {
            throw new ResourceNotFoundException("Position not found: " + req.positionId());
        }
        // One live invitation per position; a WITHDRAWN one does not count
        // (phase_bm), so the gym can invite the coach again. Checked here so
        // the answer is a 409, not the unique index's 500.
        if (position != null && invitationRepo.existsLive(gymId, coach.getId(), position.getId())) {
            throw new ConflictException("This coach has already been invited to this position.");
        }

        GymInvitation inv = invitationRepo.save(GymInvitation.builder()
                .gym(gym)
                .coach(coach)
                .position(position)
                .message(req.message())
                // Include gym manager's contact info automatically so coach
                // knows exactly who to follow up with.
                .contactEmail(gym.getManager().getEmail())
                .contactPhone(gym.getManager().getPhoneNumber())
                .status(InvitationStatus.PENDING)
                .build());

        // An invitation is the gym reaching out cold; without a notification it
        // sits unseen until the coach happens to open the Hiring tab.
        notificationService.notify(inv.getCoach().getUser().getId(),
                "Gym invitation",
                gym.getBusinessName() + " has invited you to join them. "
                        + "Open Hiring to accept or decline.",
                "invitation.received", java.util.Map.of("gym", String.valueOf(gym.getBusinessName())));

        return toResponse(inv);
    }

    @Transactional
    public InvitationResponse respond(Long invitationId, RespondInvitationRequest req) {
        GymInvitation inv = invitationRepo.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found: " + invitationId));
        // A WITHDRAWN one (its gym was suspended, phase_bj) cannot be answered.
        // Reinstating the gym makes it PENDING again where that still makes
        // sense (phase_bm); one it did not give back is over.
        if (inv.getStatus() == InvitationStatus.WITHDRAWN) {
            throw new ConflictException("This invitation was withdrawn when the gym was suspended, "
                    + "so it can no longer be answered.");
        }
        InvitationStatus decision = InvitationStatus.valueOf(req.decision().toUpperCase());
        if (decision != InvitationStatus.ACCEPTED && decision != InvitationStatus.DECLINED) {
            throw new com.example.fitlink.common.exception.BadRequestException(
                    "Decision must be ACCEPTED or DECLINED.");
        }
        inv.setStatus(decision);
        inv.setRespondedAt(LocalDateTime.now());
        return toResponse(invitationRepo.save(inv));
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> listForGym(Long gymId) {
        return invitationRepo.findByGymId(gymId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> listForCoach(Long coachProfileId) {
        return invitationRepo.findByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    private InvitationResponse toResponse(GymInvitation inv) {
        return new InvitationResponse(
                inv.getId(), inv.getGym().getId(), inv.getGym().getBusinessName(),
                inv.getCoach().getId(), inv.getCoach().getUser().getFullName(),
                inv.getPosition() == null ? null : inv.getPosition().getId(),
                inv.getPosition() == null ? null : inv.getPosition().getTitle(),
                inv.getMessage(), inv.getContactEmail(), inv.getContactPhone(),
                inv.getStatus().name(),
                inv.getSentAt() == null ? null : inv.getSentAt().toString()
        );
    }
}
