package com.example.fitlink.booking.controller;

import jakarta.validation.Valid;
import com.example.fitlink.booking.dto.BookingDtos.AttachCalendarEventRequest;
import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CompleteBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.ReassignCoachRequest;
import com.example.fitlink.booking.dto.BookingDtos.SaveSessionNoteRequest;
import com.example.fitlink.booking.dto.BookingDtos.SessionNoteResponse;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.common.exception.ConflictException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.example.fitlink.booking.service.BookingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final SessionOwnership sessionOwnership;

    /**
     * US-05a.
     *
     * <p>The client came from the body and there is no path variable here at
     * all, so `OwnershipGuard` never had anything to pin: any signed-in client
     * could book in a stranger's name, and with {@code useCredit} the service
     * subtracts the price from <em>that</em> client's balance. Same shape as
     * the class-registration hole, and the same fix.
     */
    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(@Valid @RequestBody CreateBookingRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.createBooking(
                new CreateBookingRequest(client, request.availabilitySlotId(), request.sessionType(),
                        request.price(), request.clientPackageId(), request.clientMembershipId(),
                        request.promoCode(), request.useCredit(), request.randomCoach(),
                        request.paymentMethod())));
    }

    /** US-05b — backend calls this once the Google Calendar event exists. */
    @PatchMapping("/{bookingId}/calendar-event")
    public ResponseEntity<BookingResponse> attachCalendarEvent(
            @PathVariable Long bookingId,
            @Valid @RequestBody AttachCalendarEventRequest request) {
        return ResponseEntity.ok(bookingService.attachCalendarEvent(bookingId, request));
    }

    @GetMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> getById(@PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.getById(bookingId));
    }

    /** Newest first, bounded by default — see {@link com.example.fitlink.common.web.PageParams}. */
    @GetMapping("/client/{clientProfileId}")
    public ResponseEntity<List<BookingResponse>> listForClient(
            @PathVariable Long clientProfileId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(bookingService.listForClient(clientProfileId,
                com.example.fitlink.common.web.PageParams.of(page, size).toPageable()));
    }

    @GetMapping("/coach/{coachProfileId}")
    public ResponseEntity<List<BookingResponse>> listForCoach(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(bookingService.listForCoach(coachProfileId,
                com.example.fitlink.common.web.PageParams.of(page, size).toPageable()));
    }

    @PatchMapping("/{bookingId}/cancel")
    public ResponseEntity<BookingResponse> cancel(@PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.cancelBooking(bookingId));
    }

    /**
     * US-58a — coach cancels a confirmed session they're booked for.
     *
     * <p>The service checks that {@code coachProfileId} is the booking's coach,
     * but both halves used to come from the caller, so the booking's
     * <em>client</em> satisfied it by passing the coach id they can already see
     * on the booking. That bought them a coach-cancellation instead of their
     * own: a full refund regardless of notice, a flat fee charged to the coach,
     * and a strike toward the coach's admin-review flag. Pinned to the session.
     */
    @PatchMapping("/{bookingId}/coach-cancel")
    public ResponseEntity<BookingResponse> coachCancel(
            @PathVariable Long bookingId,
            @RequestParam(required = false) Long coachProfileId) {
        return ResponseEntity.ok(bookingService.coachCancelBooking(
                bookingId, sessionOwnership.requireOwnCoachProfile(coachProfileId)));
    }

    /**
     * The coach's "Mark as completed": ATTENDED -> COMPLETED. Coach-only —
     * clients never complete — and only for a session whose QR was scanned
     * (BookingServiceImpl.completeBookingAsCoach). Pressed twice, the second
     * answers with the completed booking and changes nothing.
     *
     * <p>This had no ownership check at all, and completion is not a neutral
     * act: it can charge the coach for a missing online plan.
     * {@code completedBy} was a free string from the body, so it is pinned
     * here rather than accepted.
     */
    @PatchMapping("/{bookingId}/complete")
    public ResponseEntity<BookingResponse> complete(
            @PathVariable Long bookingId,
            @Valid @RequestBody(required = false) CompleteBookingRequest request) {
        Long actingCoach = sessionOwnership.requireOwnCoachProfile(null);
        // null only for an admin, who has no coach profile to act as and keeps
        // the explicit-addressing bypass they have everywhere else. Stamped as
        // theirs; the admin booking screen is the usual way (AdminBookingService).
        return ResponseEntity.ok(actingCoach == null
                ? bookingService.completeBooking(bookingId, "ADMIN")
                : bookingService.completeBookingAsCoach(bookingId, actingCoach));
    }

    /**
     * US-20 — coach-only private note, one per booking.
     *
     * <p>Same claimed-id weakness as coach-cancel, and the note is private to
     * the coach: the booking's client could pass the coach's id to read what
     * was written about them, and to overwrite it.
     */
    @PutMapping("/{bookingId}/session-note")
    public ResponseEntity<SessionNoteResponse> saveSessionNote(
            @PathVariable Long bookingId,
            @RequestParam(required = false) Long coachProfileId,
            @Valid @RequestBody SaveSessionNoteRequest request) {
        return ResponseEntity.ok(bookingService.saveSessionNote(
                bookingId, sessionOwnership.requireOwnCoachProfile(coachProfileId), request));
    }

    @GetMapping("/{bookingId}/session-note")
    public ResponseEntity<SessionNoteResponse> getSessionNote(
            @PathVariable Long bookingId,
            @RequestParam(required = false) Long coachProfileId) {
        return ResponseEntity.ok(bookingService.getSessionNote(
                bookingId, sessionOwnership.requireOwnCoachProfile(coachProfileId)));
    }

    /** "Random coach" gym-generated bookings awaiting the gym's confirmation.
     *  A suspended gym sees only the package sessions among them. */
    @GetMapping("/gym/{gymId}/pending-assignments")
    public ResponseEntity<List<BookingResponse>> listPendingAssignments(
            @PathVariable Long gymId, @AuthenticationPrincipal AuthenticatedUser me) {
        List<BookingResponse> pending = bookingService.listPendingAssignmentsForGym(gymId);
        if (me != null && me.suspended()) {
            pending = pending.stream().filter(b -> b.clientPackageId() != null).toList();
        }
        return ResponseEntity.ok(pending);
    }

    @PatchMapping("/{bookingId}/confirm-assignment")
    public ResponseEntity<BookingResponse> confirmAssignment(
            @PathVariable Long bookingId, @AuthenticationPrincipal AuthenticatedUser me) {
        requirePackageSessionIfSuspended(bookingId, me);
        return ResponseEntity.ok(bookingService.confirmAssignment(bookingId));
    }

    @PatchMapping("/{bookingId}/reassign-coach")
    public ResponseEntity<BookingResponse> reassignCoach(
            @PathVariable Long bookingId, @Valid @RequestBody ReassignCoachRequest request,
            @AuthenticationPrincipal AuthenticatedUser me) {
        requirePackageSessionIfSuspended(bookingId, me);
        return ResponseEntity.ok(bookingService.reassignCoach(bookingId, request.coachProfileId()));
    }

    /**
     * A suspended gym reaches the two calls above (SuspendedAccountAccess) only
     * to finish a package a client already paid for (owner decision
     * 2026-09-20). Anything else it assigns is new business, which suspension
     * stops.
     */
    private void requirePackageSessionIfSuspended(Long bookingId, AuthenticatedUser me) {
        if (me == null || !me.suspended()) return;
        if (bookingService.getById(bookingId).clientPackageId() == null) {
            throw new ConflictException("Your account is suspended, so you can only assign sessions booked "
                    + "from a package a client already holds.");
        }
    }
}