package com.example.fitlink.workout.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequestRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.RequestableSessionResponse;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanRequestResponse;
import com.example.fitlink.workout.model.WorkoutPlanRequest;
import com.example.fitlink.workout.model.WorkoutPlanRequestStatus;
import com.example.fitlink.workout.repository.WorkoutPlanRepository;
import com.example.fitlink.workout.repository.WorkoutPlanRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * "Write me a plan for this session" — the third of the three requests, and the
 * only one keyed on a booking rather than a day.
 *
 * <p>It asks nothing about packages. The client already paid for the session,
 * however they paid, and the plan is part of coaching it; the entitlement
 * question the diet and grocery requests spend a whole component on simply
 * doesn't arise here. What it checks instead is the session: theirs, online,
 * still upcoming, no plan already written, nothing already asked.
 */
@Service
@RequiredArgsConstructor
public class WorkoutPlanRequestServiceImpl implements WorkoutPlanRequestService {

    private final WorkoutPlanRequestRepository requestRepository;
    private final WorkoutPlanRepository planRepository;
    private final BookingRepository bookingRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public List<RequestableSessionResponse> listRequestableSessions(Long clientProfileId) {
        return bookingRepository.findByClientIdOrderByScheduledStartDesc(clientProfileId).stream()
                // In-person sessions are left out of the picker entirely rather
                // than listed as blocked: the coach is in the room, and a plan
                // is not the deliverable. Showing every gym session greyed out
                // would bury the online ones this is for.
                .filter(this::isOnline)
                .sorted((a, b) -> a.getScheduledStart().compareTo(b.getScheduledStart()))
                .map(this::toRequestable)
                .toList();
    }

    @Override
    @Transactional
    public WorkoutPlanRequestResponse request(Long clientProfileId, Long bookingId,
                                              CreateWorkoutPlanRequestRequest request) {
        Booking booking = findOwnedBooking(clientProfileId, bookingId);

        String blocked = blockedReason(booking);
        if (blocked != null) throw new ConflictException(blocked);

        WorkoutPlanRequest saved = requestRepository.save(WorkoutPlanRequest.builder()
                .booking(booking)
                .client(booking.getClient())
                .coach(booking.getCoach())
                .status(WorkoutPlanRequestStatus.PENDING)
                .note(request == null ? null : blankToNull(request.note()))
                .build());

        // Without this it shows up only as a badge on a screen the coach may
        // not open before the session — which is exactly too late.
        notificationService.notify(booking.getCoach().getUser().getId(),
                "Workout plan requested",
                booking.getClient().getUser().getFullName()
                        + " asked you for a workout plan for their online session on "
                        + booking.getScheduledStart().toLocalDate() + ".",
                "workout.requested",
                Map.of("client", String.valueOf(booking.getClient().getUser().getFullName()),
                        "date", String.valueOf(booking.getScheduledStart().toLocalDate())));

        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkoutPlanRequestResponse> listForClient(Long clientProfileId) {
        return requestRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public void cancel(Long clientProfileId, Long requestId) {
        WorkoutPlanRequest req = requestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Request not found: " + requestId));
        if (!req.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This request doesn't belong to you.");
        }
        if (req.getStatus() != WorkoutPlanRequestStatus.PENDING) {
            throw new ConflictException("Your coach has already written this plan.");
        }
        // Deleted rather than flagged: the unique index is on booking_id alone,
        // so a cancelled row left behind would stop the client ever asking
        // about that session again.
        requestRepository.delete(req);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkoutPlanRequestResponse> listPendingForCoach(Long coachProfileId) {
        return requestRepository
                .findByCoachIdAndStatus(coachProfileId, WorkoutPlanRequestStatus.PENDING).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public void fulfilFor(Long bookingId) {
        requestRepository.findByBookingId(bookingId)
                .filter(r -> r.getStatus() == WorkoutPlanRequestStatus.PENDING)
                .ifPresent(r -> {
                    r.setStatus(WorkoutPlanRequestStatus.FULFILLED);
                    r.setRespondedAt(LocalDateTime.now());
                    requestRepository.save(r);
                });
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * Why this session can't be asked about, or null when it can.
     *
     * <p>One method behind both the picker and the write path, so the button
     * the client sees and the rule the server applies can't drift apart.
     */
    private String blockedReason(Booking booking) {
        if (!isOnline(booking)) {
            return "Workout plans are for online sessions — in person your coach takes you through it.";
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return "This session was cancelled.";
        }
        // A plan for a session already over would be a plan for nothing; the
        // same reason a coach may only write one while the booking is CONFIRMED.
        if (booking.getStatus() == BookingStatus.COMPLETED) {
            return "This session has already happened.";
        }
        if (planRepository.findByBookingId(booking.getId()).isPresent()) {
            return "Your coach has already written a plan for this session.";
        }
        if (requestRepository.findByBookingId(booking.getId()).isPresent()) {
            return "You've already asked for a plan for this session.";
        }
        return null;
    }

    /**
     * Whether the session happens online.
     *
     * <p>The slot's own flag wins where there is a slot, and the booking's
     * session type is the fallback for rows taken before delivery modes
     * existed — the same order the client's and coach's booking lists use.
     * Booking already refuses a slot and a type that disagree, so this is a
     * tie-break that should never fire; matching the screens exactly means it
     * cannot fire differently on the two sides if it ever does.
     */
    private boolean isOnline(Booking b) {
        if (b.getAvailabilitySlot() != null && b.getAvailabilitySlot().getDeliveryMode() != null) {
            return b.getAvailabilitySlot().getDeliveryMode() == DeliveryMode.ONLINE;
        }
        return b.getSessionType() != null && b.getSessionType().isOnline();
    }

    private RequestableSessionResponse toRequestable(Booking b) {
        boolean hasPlan = planRepository.findByBookingId(b.getId()).isPresent();
        Optional<WorkoutPlanRequest> existing = requestRepository.findByBookingId(b.getId());
        return new RequestableSessionResponse(
                b.getId(),
                b.getCoach().getId(),
                b.getCoach().getUser().getFullName(),
                b.getScheduledStart(),
                b.getSessionType().name(),
                blockedReason(b),
                hasPlan,
                existing.map(r -> r.getStatus() == WorkoutPlanRequestStatus.PENDING).orElse(false));
    }

    private Booking findOwnedBooking(Long clientProfileId, Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        // An external booking (phase_bq) has no client, so it is nobody's here.
        if (booking.getClient() == null || !booking.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This session isn't yours.");
        }
        return booking;
    }

    private WorkoutPlanRequestResponse toResponse(WorkoutPlanRequest r) {
        return new WorkoutPlanRequestResponse(
                r.getId(),
                r.getBooking().getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getCoach().getId(),
                r.getCoach().getUser().getFullName(),
                r.getStatus().name(),
                r.getNote(),
                r.getBooking().getScheduledStart(),
                r.getCreatedAt(),
                r.getRespondedAt());
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
