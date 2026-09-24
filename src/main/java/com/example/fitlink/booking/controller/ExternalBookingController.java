package com.example.fitlink.booking.controller;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateExternalBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.UpdateExternalBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * A coach's external bookings (phase_bq): people who booked with the coach
 * directly, entered by name and phone to hold a seat in one of the coach's
 * slots. They are ordinary rows in {@code bookings}, so they come back in the
 * coach's booking list ({@code GET /api/bookings/coach/{id}}) and cancel through
 * the coach's own cancel ({@code PATCH /api/bookings/{id}/coach-cancel}), which
 * for an external booking applies no window, fee, refund or strike.
 *
 * <p>Coach-only: {@code external-bookings} is in neither of OwnershipGuard's
 * coach allowlists, so the path's coach id must be the caller's own (an admin
 * passes as everywhere); RolePolicy's {@code /api/coaches/**} rule is COACH.
 */
@RestController
@RequestMapping("/api/coaches/{coachProfileId}/external-bookings")
@RequiredArgsConstructor
public class ExternalBookingController {

    private final BookingService bookingService;

    @PostMapping
    public ResponseEntity<BookingResponse> create(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateExternalBookingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(bookingService.createExternalBooking(coachProfileId, request));
    }

    /** Name and phone only — an external booking stays external, on its seat. */
    @PatchMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> update(
            @PathVariable Long coachProfileId, @PathVariable Long bookingId,
            @Valid @RequestBody UpdateExternalBookingRequest request) {
        return ResponseEntity.ok(bookingService.updateExternalBooking(bookingId, coachProfileId, request));
    }
}
