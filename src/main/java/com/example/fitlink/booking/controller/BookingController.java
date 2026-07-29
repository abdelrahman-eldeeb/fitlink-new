package com.example.fitlink.booking.controller;

import com.example.fitlink.booking.dto.BookingDtos.AttachCalendarEventRequest;
import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CompleteBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.ReassignCoachRequest;
import com.example.fitlink.booking.dto.BookingDtos.SaveSessionNoteRequest;
import com.example.fitlink.booking.dto.BookingDtos.SessionNoteResponse;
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

    /** US-05a */
    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(@RequestBody CreateBookingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.createBooking(request));
    }

    /** US-05b — backend calls this once the Google Calendar event exists. */
    @PatchMapping("/{bookingId}/calendar-event")
    public ResponseEntity<BookingResponse> attachCalendarEvent(
            @PathVariable Long bookingId,
            @RequestBody AttachCalendarEventRequest request) {
        return ResponseEntity.ok(bookingService.attachCalendarEvent(bookingId, request));
    }

    @GetMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> getById(@PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.getById(bookingId));
    }

    @GetMapping("/client/{clientProfileId}")
    public ResponseEntity<List<BookingResponse>> listForClient(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(bookingService.listForClient(clientProfileId));
    }

    @GetMapping("/coach/{coachProfileId}")
    public ResponseEntity<List<BookingResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(bookingService.listForCoach(coachProfileId));
    }

    @PatchMapping("/{bookingId}/cancel")
    public ResponseEntity<BookingResponse> cancel(@PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.cancelBooking(bookingId));
    }

    /** US-58a — coach cancels a confirmed session they're booked for. */
    @PatchMapping("/{bookingId}/coach-cancel")
    public ResponseEntity<BookingResponse> coachCancel(
            @PathVariable Long bookingId, @RequestParam Long coachProfileId) {
        return ResponseEntity.ok(bookingService.coachCancelBooking(bookingId, coachProfileId));
    }

    /** completedBy is "COACH" (manual) or "SYSTEM" (auto-completion timeout); clients no longer self-complete. */
    @PatchMapping("/{bookingId}/complete")
    public ResponseEntity<BookingResponse> complete(
            @PathVariable Long bookingId,
            @RequestBody(required = false) CompleteBookingRequest request) {
        String completedBy = request != null && request.completedBy() != null ? request.completedBy() : "COACH";
        return ResponseEntity.ok(bookingService.completeBooking(bookingId, completedBy));
    }

    /** US-20 — coach-only private note, one per booking. */
    @PutMapping("/{bookingId}/session-note")
    public ResponseEntity<SessionNoteResponse> saveSessionNote(
            @PathVariable Long bookingId,
            @RequestParam Long coachProfileId,
            @RequestBody SaveSessionNoteRequest request) {
        return ResponseEntity.ok(bookingService.saveSessionNote(bookingId, coachProfileId, request));
    }

    @GetMapping("/{bookingId}/session-note")
    public ResponseEntity<SessionNoteResponse> getSessionNote(
            @PathVariable Long bookingId,
            @RequestParam Long coachProfileId) {
        return ResponseEntity.ok(bookingService.getSessionNote(bookingId, coachProfileId));
    }

    /** "Random coach" gym-generated bookings awaiting the gym's confirmation. */
    @GetMapping("/gym/{gymId}/pending-assignments")
    public ResponseEntity<List<BookingResponse>> listPendingAssignments(@PathVariable Long gymId) {
        return ResponseEntity.ok(bookingService.listPendingAssignmentsForGym(gymId));
    }

    @PatchMapping("/{bookingId}/confirm-assignment")
    public ResponseEntity<BookingResponse> confirmAssignment(@PathVariable Long bookingId) {
        return ResponseEntity.ok(bookingService.confirmAssignment(bookingId));
    }

    @PatchMapping("/{bookingId}/reassign-coach")
    public ResponseEntity<BookingResponse> reassignCoach(
            @PathVariable Long bookingId, @RequestBody ReassignCoachRequest request) {
        return ResponseEntity.ok(bookingService.reassignCoach(bookingId, request.coachProfileId()));
    }
}