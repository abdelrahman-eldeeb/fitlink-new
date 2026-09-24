package com.example.fitlink.booking.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.booking.dto.AdminBookingDtos.AdminBookingDetail;
import com.example.fitlink.booking.dto.AdminBookingDtos.AdminBookingPage;
import com.example.fitlink.booking.dto.AdminBookingDtos.RefundRequest;
import com.example.fitlink.booking.dto.AdminBookingDtos.SetStatusRequest;
import com.example.fitlink.booking.service.AdminBookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * Admin → Bookings. Under {@code /api/admin/**}, so ADMIN by route rule in
 * SecurityConfig and RolePolicy — no client, coach or gym reaches any of it.
 * Which change a booking may take is AdminBookingService's decision, made
 * again under the booking's lock on every request.
 */
@RestController
@RequestMapping("/api/admin/bookings")
@RequiredArgsConstructor
public class AdminBookingController {

    private final AdminBookingService adminBookingService;

    @GetMapping
    public ResponseEntity<AdminBookingPage> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(adminBookingService.list(status, from, to, q, page, size));
    }

    @GetMapping("/{bookingId}")
    public ResponseEntity<AdminBookingDetail> detail(@PathVariable Long bookingId) {
        return ResponseEntity.ok(adminBookingService.detail(bookingId));
    }

    /** Cancel, no-show, or a correction — {@code status} is the lifecycle status wanted. */
    @PatchMapping("/{bookingId}/status")
    public ResponseEntity<AdminBookingDetail> setStatus(@PathVariable Long bookingId,
                                                        @Valid @RequestBody SetStatusRequest request,
                                                        @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(adminBookingService.setStatus(bookingId, request.status(), request.reason(),
                me.userId()));
    }

    /** The manual refund of a booking an admin cancelled or no-showed. */
    @PostMapping("/{bookingId}/refund")
    public ResponseEntity<AdminBookingDetail> refund(@PathVariable Long bookingId,
                                                     @Valid @RequestBody(required = false) RefundRequest request,
                                                     @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(adminBookingService.refund(bookingId,
                request == null ? null : request.reason(), me.userId()));
    }
}
