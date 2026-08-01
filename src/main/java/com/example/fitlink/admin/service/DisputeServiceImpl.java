package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.*;
import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.SuspensionCascadeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DisputeServiceImpl implements DisputeService {

    /** US-33b — accumulating this many reports auto-suspends the account pending admin review. */
    private static final int AUTO_SUSPEND_THRESHOLD = 5;

    private final DisputeRepository           disputeRepository;
    private final BookingRepository           bookingRepository;
    private final UserRepository              userRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final SuspensionCascadeService     suspensionCascadeService;
    private final CreditNotifier              creditNotifier;
    private final NotificationService         notificationService;

    @Override
    @Transactional
    public DisputeResponse raise(RaiseDisputeRequest request) {
        var booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found: " + request.bookingId()));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(booking)
                .classRegistration(null)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser());

        return toResponse(d);
    }

    @Override
    @Transactional
    public DisputeResponse raiseForClass(Long classRegistrationId, RaiseDisputeRequest request) {
        ClassRegistration reg = classRegistrationRepository.findById(classRegistrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + classRegistrationId));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(null)
                .classRegistration(reg)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        incrementReportsAndMaybeAutoSuspend(reg.getClassSchedule().getGym().getManager());

        return toResponse(d);
    }

    /** US-33b — every dispute raised against a coach's booking or a gym's
     *  class counts as one report against that provider's account. Once
     *  already suspended, further reports don't re-trigger anything. */
    private void incrementReportsAndMaybeAutoSuspend(User target) {
        if (target.getStatus() == UserStatus.SUSPENDED) return;
        target.setReportCount(target.getReportCount() + 1);
        if (target.getReportCount() >= AUTO_SUSPEND_THRESHOLD) {
            target.setStatus(UserStatus.SUSPENDED);
            target.setAutoSuspended(true);
            target.setSuspensionReason("Automatically suspended pending admin review after accumulating "
                    + AUTO_SUSPEND_THRESHOLD + " reports.");
            target.setSuspendedUntil(null);
        }
        User saved = userRepository.save(target);
        if (saved.getStatus() == UserStatus.SUSPENDED && Boolean.TRUE.equals(saved.getAutoSuspended())) {
            suspensionCascadeService.cascadeForUser(saved);
        }
    }

    @Override
    @Transactional
    public DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request) {
        Dispute d = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));
        d.setResolutionNotes(request.resolutionNotes());
        d.setRefundIssued(request.refundIssued());
        d.setStatus(DisputeStatus.RESOLVED);
        d.setResolvedAt(LocalDateTime.now());

        notificationService.notify(disputeClientUserId(d), "Dispute resolved",
                "An admin reviewed your report and resolved it."
                        + (Boolean.TRUE.equals(request.refundIssued())
                                ? " A refund was approved — claim it from My Credit." : "")
                        + (request.resolutionNotes() != null && !request.resolutionNotes().isBlank()
                                ? " Notes: " + request.resolutionNotes() : ""));

        return toResponse(disputeRepository.save(d));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DisputeResponse> listOpen() {
        return disputeRepository.findByStatus(DisputeStatus.OPEN)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DisputeResponse getByBookingId(Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No dispute found for booking: " + bookingId));
    }

    @Override
    @Transactional
    public DisputeResponse redeem(Long disputeId) {
        Dispute d = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));

        if (!Boolean.TRUE.equals(d.getRefundIssued())) {
            throw new ConflictException("This dispute has no refund to redeem.");
        }
        if (Boolean.TRUE.equals(d.getRedeemed())) {
            throw new ConflictException("This refund has already been redeemed.");
        }

        ClientProfile client;
        BigDecimal amount;
        if (d.getBooking() != null) {
            client = d.getBooking().getClient();
            amount = d.getBooking().getPrice();
        } else {
            client = d.getClassRegistration().getClient();
            amount = d.getClassRegistration().getClassSchedule().getPriceEgp();
        }
        if (amount == null) amount = BigDecimal.ZERO;

        client.setCreditBalance(client.getCreditBalance().add(amount));
        clientProfileRepository.save(client);
        creditNotifier.credited(client.getUser().getId(), amount,
                "your dispute was resolved in your favour");

        d.setRedeemed(true);
        return toResponse(disputeRepository.save(d));
    }

    /** A dispute hangs off either a booking or a class registration. */
    private Long disputeClientUserId(Dispute d) {
        return d.getBooking() != null
                ? d.getBooking().getClient().getUser().getId()
                : d.getClassRegistration().getClient().getUser().getId();
    }

    // ── helper ────────────────────────────────────────────────────────────────

    public DisputeResponse toResponse(Dispute d) {
        String coachName = null, clientName = null, gymName = null;
        if (d.getBooking() != null) {
            coachName = d.getBooking().getCoach().getUser().getFullName();
            clientName = d.getBooking().getClient().getUser().getFullName();
        } else if (d.getClassRegistration() != null) {
            clientName = d.getClassRegistration().getClient().getUser().getFullName();
            gymName = d.getClassRegistration().getClassSchedule().getGym().getBusinessName();
        }
        return new DisputeResponse(
                d.getId(),
                d.getBooking() != null ? d.getBooking().getId() : null,
                d.getClassRegistration() != null ? d.getClassRegistration().getId() : null,
                d.getReason(),
                d.getStatus().name(),
                d.getResolutionNotes(),
                d.getRefundIssued(),
                d.getRedeemed(),
                d.getResolvedAt() != null ? d.getResolvedAt().toString() : null,
                coachName,
                clientName,
                gymName
        );
    }
}
