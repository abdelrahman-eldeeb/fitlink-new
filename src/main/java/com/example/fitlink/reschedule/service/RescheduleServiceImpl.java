package com.example.fitlink.reschedule.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.reschedule.dto.RescheduleDtos.ProposeRescheduleRequest;
import com.example.fitlink.reschedule.dto.RescheduleDtos.RescheduleRequestResponse;
import com.example.fitlink.reschedule.model.RescheduleRequest;
import com.example.fitlink.reschedule.model.RescheduleRequester;
import com.example.fitlink.reschedule.model.RescheduleStatus;
import com.example.fitlink.reschedule.repository.RescheduleRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/** US-60a/US-60b — either party proposes a new time for a confirmed
 *  session by picking one of the coach's other open slots; the other party
 *  approves or rejects. Requests can't be made or approved once inside the
 *  2-hour cancellation window (CancellationWindow, same cutoff as
 *  late-cancellation penalties). */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class RescheduleServiceImpl {

    private final RescheduleRequestRepository rescheduleRequestRepository;
    private final BookingRepository bookingRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final NotificationService notificationService;
    private final com.example.fitlink.booking.service.SlotCapacityService slotCapacityService;

    @Transactional
    RescheduleRequestResponse propose(Long bookingId, ProposeRescheduleRequest request) {
        Booking booking = findBooking(bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("Only confirmed bookings can be rescheduled.");
        }
        if (CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) {
            throw new ConflictException("Too close to the session start time to request a reschedule.");
        }
        if (rescheduleRequestRepository.findByBookingIdAndStatus(bookingId, RescheduleStatus.PENDING).isPresent()) {
            throw new ConflictException("There's already a pending reschedule request for this session.");
        }

        RescheduleRequester requester = RescheduleRequester.valueOf(request.requestedBy());
        requireParty(booking, requester, request.requesterProfileId());

        AvailabilitySlot proposedSlot = availabilitySlotRepository.findById(request.proposedSlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Slot not found: " + request.proposedSlotId()));
        if (!proposedSlot.getCoach().getId().equals(booking.getCoach().getId())) {
            throw new ConflictException("The proposed slot must belong to the same coach.");
        }
        if (slotCapacityService.isFull(proposedSlot)) {
            throw new ConflictException("That slot is no longer available.");
        }
        if (proposedSlot.getId().equals(booking.getAvailabilitySlot().getId())) {
            throw new ConflictException("That's already the current time for this session.");
        }

        // Saving the request is what reserves the seat — a pending proposal
        // counts toward the slot's capacity, so nobody else can take the last
        // one while this is outstanding.
        RescheduleRequest saved = rescheduleRequestRepository.saveAndFlush(RescheduleRequest.builder()
                .booking(booking)
                .proposedSlot(proposedSlot)
                .requestedBy(requester)
                .status(RescheduleStatus.PENDING)
                .build());
        slotCapacityService.refreshFullFlag(proposedSlot);

        Long notifyUserId = requester == RescheduleRequester.CLIENT
                ? booking.getCoach().getUser().getId()
                : booking.getClient().getUser().getId();
        notificationService.notify(notifyUserId, "Reschedule requested",
                "A new time has been proposed for your session on "
                        + booking.getScheduledStart().toLocalDate() + ". Review and respond.");

        return toResponse(saved);
    }

    @Transactional
    RescheduleRequestResponse approve(Long requestId, Long approverProfileId, String approverRole) {
        RescheduleRequest req = requireLiveRequest(requestId);
        Booking booking = req.getBooking();
        requireOtherParty(booking, req.getRequestedBy(), RescheduleRequester.valueOf(approverRole), approverProfileId);
        if (CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) {
            req.setStatus(RescheduleStatus.REJECTED);
            req.setRespondedAt(LocalDateTime.now());
            rescheduleRequestRepository.save(req);
            freeSlot(req.getProposedSlot());
            throw new ConflictException("Too close to the session start time to reschedule now — request auto-rejected.");
        }

        AvailabilitySlot oldSlot = booking.getAvailabilitySlot();
        AvailabilitySlot newSlot = req.getProposedSlot();

        booking.setAvailabilitySlot(newSlot);
        booking.setScheduledStart(LocalDateTime.of(newSlot.getSlotDate(), newSlot.getStartTime()));
        booking.setScheduledEnd(LocalDateTime.of(newSlot.getSlotDate(), newSlot.getEndTime()));
        bookingRepository.save(booking);

        req.setStatus(RescheduleStatus.APPROVED);
        req.setRespondedAt(LocalDateTime.now());
        rescheduleRequestRepository.save(req);

        // The seat the pending proposal held on newSlot is now held by the
        // booking itself, and oldSlot has one back — recompute both only once
        // neither change is still sitting in the persistence context.
        freeSlot(oldSlot);
        freeSlot(newSlot);

        notifyOriginator(req, "Reschedule approved",
                "Your proposed new time for the session on " + newSlot.getSlotDate() + " was approved.");

        return toResponse(req);
    }

    @Transactional
    RescheduleRequestResponse reject(Long requestId, Long approverProfileId, String approverRole) {
        RescheduleRequest req = requireLiveRequest(requestId);
        requireOtherParty(req.getBooking(), req.getRequestedBy(), RescheduleRequester.valueOf(approverRole), approverProfileId);

        req.setStatus(RescheduleStatus.REJECTED);
        req.setRespondedAt(LocalDateTime.now());
        rescheduleRequestRepository.save(req);
        freeSlot(req.getProposedSlot());

        notifyOriginator(req, "Reschedule rejected",
                "Your proposed new time was rejected. The original session time stays as booked.");

        return toResponse(req);
    }

    @Transactional(readOnly = true)
    List<RescheduleRequestResponse> listForBooking(Long bookingId) {
        return rescheduleRequestRepository.findByBookingId(bookingId).stream().map(this::toResponse).toList();
    }

    // ── helpers ──────────────────────────────────────────────────────────

    /**
     * Recomputes the slot's "no seats left" flag.
     *
     * Flushes first: the caller has just changed a request's status or a
     * booking's slot, and the seat count is a query — it would still see the
     * pre-change rows otherwise.
     */
    private void freeSlot(AvailabilitySlot slot) {
        rescheduleRequestRepository.flush();
        bookingRepository.flush();
        slotCapacityService.refreshFullFlag(slot);
    }

    private void notifyOriginator(RescheduleRequest req, String subject, String message) {
        Long userId = req.getRequestedBy() == RescheduleRequester.CLIENT
                ? req.getBooking().getClient().getUser().getId()
                : req.getBooking().getCoach().getUser().getId();
        notificationService.notify(userId, subject, message);
    }

    private void requireParty(Booking booking, RescheduleRequester role, Long profileId) {
        boolean valid = role == RescheduleRequester.CLIENT
                ? booking.getClient().getId().equals(profileId)
                : booking.getCoach().getId().equals(profileId);
        if (!valid) {
            throw new ConflictException("This booking doesn't belong to this " + role.name().toLowerCase() + ".");
        }
    }

    private void requireOtherParty(Booking booking, RescheduleRequester requestedBy,
                                    RescheduleRequester approverRole, Long approverProfileId) {
        requireParty(booking, approverRole, approverProfileId);
        if (approverRole == requestedBy) {
            throw new ConflictException("You can't respond to your own reschedule request.");
        }
    }

    private RescheduleRequest requireLiveRequest(Long requestId) {
        RescheduleRequest req = rescheduleRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Reschedule request not found: " + requestId));
        if (req.getStatus() != RescheduleStatus.PENDING) {
            throw new ConflictException("This reschedule request is no longer pending.");
        }
        return req;
    }

    private Booking findBooking(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    private RescheduleRequestResponse toResponse(RescheduleRequest r) {
        AvailabilitySlot s = r.getProposedSlot();
        return new RescheduleRequestResponse(
                r.getId(), r.getBooking().getId(), r.getRequestedBy().name(), r.getStatus().name(),
                s.getSlotDate(), s.getStartTime(), s.getEndTime(), r.getCreatedAt(), r.getRespondedAt());
    }
}

@RestController
@RequiredArgsConstructor
class RescheduleController {

    private final RescheduleServiceImpl service;

    @PostMapping("/api/bookings/{bookingId}/reschedule-requests")
    public ResponseEntity<RescheduleRequestResponse> propose(
            @PathVariable Long bookingId, @RequestBody ProposeRescheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.propose(bookingId, request));
    }

    @GetMapping("/api/bookings/{bookingId}/reschedule-requests")
    public ResponseEntity<List<RescheduleRequestResponse>> listForBooking(@PathVariable Long bookingId) {
        return ResponseEntity.ok(service.listForBooking(bookingId));
    }

    @PatchMapping("/api/reschedule-requests/{requestId}/approve")
    public ResponseEntity<RescheduleRequestResponse> approve(
            @PathVariable Long requestId, @RequestParam Long approverProfileId, @RequestParam String approverRole) {
        return ResponseEntity.ok(service.approve(requestId, approverProfileId, approverRole));
    }

    @PatchMapping("/api/reschedule-requests/{requestId}/reject")
    public ResponseEntity<RescheduleRequestResponse> reject(
            @PathVariable Long requestId, @RequestParam Long approverProfileId, @RequestParam String approverRole) {
        return ResponseEntity.ok(service.reject(requestId, approverProfileId, approverRole));
    }
}
