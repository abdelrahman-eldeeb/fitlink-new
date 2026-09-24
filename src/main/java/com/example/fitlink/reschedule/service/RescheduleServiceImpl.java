package com.example.fitlink.reschedule.service;

import jakarta.validation.Valid;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingPaymentMethod;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.reschedule.dto.RescheduleDtos.ApproveRescheduleRequest;
import com.example.fitlink.reschedule.dto.RescheduleDtos.ProposeRescheduleRequest;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;

import java.math.BigDecimal;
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
    private final com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;
    private final SessionPricingResolver sessionPricing;
    private final ClientProfileRepository clientProfileRepository;
    private final BookingRepository bookingRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final NotificationService notificationService;
    private final com.example.fitlink.booking.service.SlotCapacityService slotCapacityService;
    private final com.example.fitlink.qr.service.QrCredentialService qrCredentialService;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;

    /**
     * How many times one session may be moved.
     *
     * A slot held and released repeatedly blocks other clients from booking it,
     * and a coach can't plan around a time that keeps shifting. Two is enough
     * for a genuine clash without turning the booking into a moving target.
     */
    static final int MAX_RESCHEDULES = 2;

    @Transactional
    RescheduleRequestResponse propose(Long bookingId, ProposeRescheduleRequest request) {
        Booking booking = findBooking(bookingId);
        if (booking.isExternal()) {
            // A reschedule is a proposal the FitLink client answers in the app;
            // an external client has no app. The coach cancels and adds again.
            throw new ConflictException("An external booking can't be rescheduled — cancel it and add it again.");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("Only confirmed bookings can be rescheduled.");
        }
        if (CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) {
            throw new ConflictException("Too close to the session start time to request a reschedule.");
        }
        if (rescheduleRequestRepository.findByBookingIdAndStatus(bookingId, RescheduleStatus.PENDING).isPresent()) {
            throw new ConflictException("There's already a pending reschedule request for this session.");
        }
        // Only approved moves count against the cap — a proposal the other side
        // turned down cost nobody anything.
        if (rescheduleRequestRepository.countApprovedForBooking(bookingId) >= MAX_RESCHEDULES) {
            throw new ConflictException(
                    "This session has already been rescheduled " + MAX_RESCHEDULES
                            + " times. Cancel and book again if you need a different time.");
        }

        RescheduleRequester requester = RescheduleRequester.valueOf(request.requestedBy());
        requireParty(booking, requester, request.requesterProfileId());
        // A client who owes money cannot start a move (owner rule 2026-09-18),
        // nor accept the coach's (approve, below); declining stays open.
        if (requester == RescheduleRequester.CLIENT) {
            clientDebtGuard.requireNoDebt(booking.getClient().getId());
        }

        // A pending proposal reserves a seat, so this is a seat-taking path and
        // takes the same row lock createBooking does. Without it two proposals
        // — or a proposal and a booking — both count the last seat as free.
        AvailabilitySlot proposedSlot = availabilitySlotRepository.findByIdForUpdate(request.proposedSlotId())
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
        requireModePayable(booking, proposedSlot);
        // Not into an in-person slot while the coach's gym is suspended —
        // unless the session is drawn from a package, which carries on.
        com.example.fitlink.common.util.SuspensionGate.requireSellable(proposedSlot,
                booking.getClientPackage() != null);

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
                        + booking.getScheduledStart().toLocalDate() + ". Review and respond.",
                "reschedule.requested", java.util.Map.of("date", String.valueOf(booking.getScheduledStart().toLocalDate())));

        return toResponse(saved);
    }

    @Transactional
    RescheduleRequestResponse approve(Long requestId, Long approverProfileId,
                                      String approverRole, String paymentMethod) {
        RescheduleRequest req = requireLiveRequest(requestId);
        Booking booking = req.getBooking();
        requireOtherParty(booking, req.getRequestedBy(), RescheduleRequester.valueOf(approverRole), approverProfileId);
        // Accepting a new time is using the booking, which a client in debt
        // cannot do (owner rule 2026-09-19). Saying no is not.
        if (RescheduleRequester.valueOf(approverRole) == RescheduleRequester.CLIENT) {
            clientDebtGuard.requireNoDebt(booking.getClient().getId());
        }
        if (CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) {
            req.setStatus(RescheduleStatus.REJECTED);
            req.setRespondedAt(LocalDateTime.now());
            rescheduleRequestRepository.save(req);
            freeSlot(req.getProposedSlot());
            throw new ConflictException("Too close to the session start time to reschedule now — request auto-rejected.");
        }

        AvailabilitySlot oldSlot = booking.getAvailabilitySlot();
        AvailabilitySlot newSlot = req.getProposedSlot();

        requireModePayable(booking, newSlot);
        com.example.fitlink.common.util.SuspensionGate.requireSellable(newSlot, booking.getClientPackage() != null);
        settleModeChange(booking, oldSlot, newSlot, paymentMethod);

        // The booking's session type has to follow the slot it now sits in — a
        // booking still typed IN_PERSON in an online slot is the pair booking
        // refuses outright, and it is what both sides read the format off. One
        // field, so the coach's list and the client's both change together.
        SessionType newType = booking.getSessionType().inMode(newSlot.getDeliveryMode());
        boolean typeChanged = newType != booking.getSessionType();

        booking.setSessionType(newType);
        booking.setAvailabilitySlot(newSlot);
        booking.setScheduledStart(LocalDateTime.of(newSlot.getSlotDate(), newSlot.getStartTime()));
        booking.setScheduledEnd(LocalDateTime.of(newSlot.getSlotDate(), newSlot.getEndTime()));
        bookingRepository.save(booking);
        // The session's code lives until the session ends, so it moves with it.
        qrCredentialService.followReschedule(booking);

        req.setStatus(RescheduleStatus.APPROVED);
        req.setRespondedAt(LocalDateTime.now());
        rescheduleRequestRepository.save(req);

        // The seat the pending proposal held on newSlot is now held by the
        // booking itself, and oldSlot has one back — recompute both only once
        // neither change is still sitting in the persistence context.
        freeSlot(oldSlot);
        freeSlot(newSlot);

        notifyOriginator(req, "Reschedule approved",
                "Your proposed new time for the session on " + newSlot.getSlotDate() + " was approved.",
                "reschedule.approved",
                java.util.Map.of("date", String.valueOf(newSlot.getSlotDate())));

        // A changed format is worth saying out loud to both of them: whoever
        // proposed it only sees "approved", and the other side only agreed to a
        // time. Neither would otherwise be told the session is now delivered
        // differently.
        if (typeChanged) {
            String message = "Your session on " + newSlot.getSlotDate() + " is now "
                    + label(newSlot) + ".";
            notificationService.notify(booking.getClient().getUser().getId(),
                    "Session type changed", message,
                "reschedule.sessionTypeChanged", java.util.Map.of());
            notificationService.notify(booking.getCoach().getUser().getId(),
                    "Session type changed", message,
                "reschedule.sessionTypeChanged", java.util.Map.of());
        }

        return toResponse(req);
    }

    /**
     * Charges or refunds the difference when a reschedule crosses delivery modes.
     *
     * Costs more: the client pays by card before it goes through — the same
     * card-only rule penalties use, since there is no desk to hand cash to
     * mid-reschedule. Costs less: the gap goes back to their credit, which is
     * where every other refund on the platform lands.
     */
    private void settleModeChange(Booking booking, AvailabilitySlot oldSlot,
                                  AvailabilitySlot newSlot, String paymentMethod) {
        BigDecimal diff = priceDifference(booking.getCoach(), oldSlot, newSlot);
        if (diff.signum() == 0) return;

        /*
         * Prepaid sessions can move down in value, never up.
         *
         * The money is already spent, and the booking itself carries no price to
         * adjust — so a cheaper format is simply allowed, free, with nothing
         * refunded: the client chose to use their credit on something worth
         * less. A dearer one is refused rather than topped up, because there is
         * no per-session payment to add to. Which direction is "cheaper" comes
         * from the coach's own prices, so this works whichever way they price
         * online against in-person.
         */
        boolean prepaid = booking.getClientPackage() != null
                || booking.getClientMembership() != null;
        if (prepaid) {
            // Returning to the format the package actually covers is always
            // allowed, whatever it costs — that is what the client paid for. It
            // only matters going the other way, into a format the package
            // doesn't cover and that costs more.
            if (coversMode(booking, newSlot.getDeliveryMode())) return;

            if (diff.signum() > 0) {
                throw new ConflictException(
                        "Your " + (booking.getClientPackage() != null ? "package" : "membership")
                                + " doesn't cover " + label(newSlot) + " — it costs EGP " + diff
                                + " more than " + label(oldSlot) + ". Pick a slot of the same"
                                + " format, or book the other one separately.");
            }
            return;   // cheaper or equal: allowed, and nothing to settle
        }

        ClientProfile client = booking.getClient();

        if (diff.signum() > 0) {
            if (paymentMethod == null || !paymentMethod.equalsIgnoreCase("VISA")) {
                throw new ConflictException(
                        "Moving to " + label(newSlot) + " costs EGP " + diff
                                + " more. Confirm card payment to continue.");
            }
            booking.setPrice(booking.getPrice() == null ? diff : booking.getPrice().add(diff));
            notificationService.notify(client.getUser().getId(), "Reschedule payment taken",
                    "EGP " + diff + " was charged for moving your session to "
                            + label(newSlot) + ".",
                "reschedule.paymentTaken", java.util.Map.of("amount", String.valueOf(diff), "slot", String.valueOf(label(newSlot))));
        } else {
            BigDecimal refund = diff.negate();
            // §0.2a 2 — moved in the database, not read-modify-write.
            earningsCreditService.moveClient(client, refund);
            // Never below zero — the DB enforces it, and a negative price would
            // mean the platform owed money on the booking itself.
            booking.setPrice(booking.getPrice() == null
                    ? BigDecimal.ZERO
                    : booking.getPrice().subtract(refund).max(BigDecimal.ZERO));
            notificationService.notify(client.getUser().getId(), "Reschedule refund",
                    "EGP " + refund + " was returned to your credit for moving your session to "
                            + label(newSlot) + ".",
                "reschedule.refund", java.util.Map.of("amount", String.valueOf(refund), "slot", String.valueOf(label(newSlot))));
        }
    }

    /** Whether the purchase funding this booking is for that delivery mode.
     *  Memberships aren't format-specific, so they cover neither exclusively and
     *  fall through to the cheaper-only rule. */
    private static boolean coversMode(Booking booking, DeliveryMode mode) {
        if (booking.getClientPackage() == null) return false;
        // A package covering both formats covers the move in either direction,
        // whatever the price difference — moving between two things the client
        // already paid for costs nothing to settle.
        return booking.getClientPackage().getCoachPackage().getDeliveryMode()
                .covers(mode == DeliveryMode.ONLINE);
    }

    /**
     * Cash still owed can't follow the session online.
     *
     * Booking refuses cash on an online slot outright — there is no desk to hand
     * the money to — so a reschedule mustn't become the way in. Only outstanding
     * cash is blocked: once the coach or gym has confirmed the money arrived,
     * where the session is delivered no longer has anything to do with paying
     * for it.
     */
    private static void requireModePayable(Booking booking, AvailabilitySlot slot) {
        if (slot.getDeliveryMode() == DeliveryMode.ONLINE
                && booking.getPaymentMethod() == BookingPaymentMethod.CASH
                && booking.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
            throw new ConflictException(
                    "The cash for this session hasn't been handed over yet, so it can't move to "
                            + "an online slot. Settle the payment first, or pick an in-person slot.");
        }
    }

    private static String label(AvailabilitySlot s) {
        return s.getDeliveryMode() == DeliveryMode.ONLINE ? "an online session" : "an in-person session";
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
                "Your proposed new time was rejected. The original session time stays as booked.",
                "reschedule.rejected", java.util.Map.of());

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

    private void notifyOriginator(RescheduleRequest req, String subject, String message,
                                  String messageKey, java.util.Map<String, String> params) {
        Long userId = req.getRequestedBy() == RescheduleRequester.CLIENT
                ? req.getBooking().getClient().getUser().getId()
                : req.getBooking().getCoach().getUser().getId();
        notificationService.notify(userId, subject, message, messageKey, params);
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
        AvailabilitySlot current = r.getBooking().getAvailabilitySlot();
        return new RescheduleRequestResponse(
                r.getId(), r.getBooking().getId(), r.getRequestedBy().name(), r.getStatus().name(),
                s.getSlotDate(), s.getStartTime(), s.getEndTime(), r.getCreatedAt(), r.getRespondedAt(),
                current.getDeliveryMode().name(), s.getDeliveryMode().name(),
                priceDifference(r.getBooking().getCoach(), current, s));
    }

    /**
     * What moving between delivery modes costs, from the client's side.
     *
     * In-person and online are priced separately, so switching is not free.
     * Positive means the new mode costs more and the client owes the gap;
     * negative means it costs less and the gap comes back to them. Same mode on
     * both sides is always zero, whatever the individual prices are.
     */
    private BigDecimal priceDifference(CoachProfile coach,
                                       AvailabilitySlot from, AvailabilitySlot to) {
        if (from.getDeliveryMode() == to.getDeliveryMode()) return BigDecimal.ZERO;

        BigDecimal fromPrice = sessionPricing.resolve(
                coach, sessionPricing.sessionTypeIdFor(from.getDeliveryMode()));
        BigDecimal toPrice = sessionPricing.resolve(
                coach, sessionPricing.sessionTypeIdFor(to.getDeliveryMode()));
        if (fromPrice == null || toPrice == null) return BigDecimal.ZERO;
        return toPrice.subtract(fromPrice);
    }
}

@RestController
@RequiredArgsConstructor
class RescheduleController {

    private final RescheduleServiceImpl service;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    @PostMapping("/api/bookings/{bookingId}/reschedule-requests")
    public ResponseEntity<RescheduleRequestResponse> propose(
            @PathVariable Long bookingId, @Valid @RequestBody ProposeRescheduleRequest request) {
        // requestedBy and requesterProfileId both came from the body — see
        // SessionOwnership.requireOwnParty on why a caller-declared role is the
        // dangerous half. Rebuilt from the session before the service sees it.
        var party = sessionOwnership.requireOwnParty(request.requesterProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.propose(bookingId,
                party.role() == null ? request : new ProposeRescheduleRequest(
                        request.proposedSlotId(), party.role().name(), party.profileId())));
    }

    @GetMapping("/api/bookings/{bookingId}/reschedule-requests")
    public ResponseEntity<List<RescheduleRequestResponse>> listForBooking(@PathVariable Long bookingId) {
        return ResponseEntity.ok(service.listForBooking(bookingId));
    }

    @PatchMapping("/api/reschedule-requests/{requestId}/approve")
    public ResponseEntity<RescheduleRequestResponse> approve(
            @PathVariable Long requestId,
            @RequestParam(required = false) Long approverProfileId,
            @RequestParam(required = false) String approverRole,
            @Valid @RequestBody(required = false) ApproveRescheduleRequest body) {
        var party = sessionOwnership.requireOwnParty(approverProfileId);
        return ResponseEntity.ok(service.approve(requestId, party.profileId(),
                party.role() == null ? approverRole : party.role().name(),
                body == null ? null : body.paymentMethod()));
    }

    @PatchMapping("/api/reschedule-requests/{requestId}/reject")
    public ResponseEntity<RescheduleRequestResponse> reject(
            @PathVariable Long requestId,
            @RequestParam(required = false) Long approverProfileId,
            @RequestParam(required = false) String approverRole) {
        var party = sessionOwnership.requireOwnParty(approverProfileId);
        return ResponseEntity.ok(service.reject(requestId, party.profileId(),
                party.role() == null ? approverRole : party.role().name()));
    }
}
