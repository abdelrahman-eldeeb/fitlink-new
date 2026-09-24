package com.example.fitlink.schedule.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.booking.dto.AdminBookingDtos.AdminBookingDetail;
import com.example.fitlink.booking.dto.AdminBookingDtos.AdminBookingPage;
import com.example.fitlink.booking.dto.AdminBookingDtos.RefundRequest;
import com.example.fitlink.booking.dto.AdminBookingDtos.SetStatusRequest;
import com.example.fitlink.schedule.service.AdminClassRegistrationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * Admin → Bookings → Classes: the class-place twin of AdminBookingController,
 * same shapes and rules. Under {@code /api/admin/**}, so ADMIN only.
 */
@RestController
@RequestMapping("/api/admin/class-registrations")
@RequiredArgsConstructor
public class AdminClassRegistrationController {

    private final AdminClassRegistrationService service;

    @GetMapping
    public ResponseEntity<AdminBookingPage> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(service.list(status, from, to, q, page, size));
    }

    @GetMapping("/{registrationId}")
    public ResponseEntity<AdminBookingDetail> detail(@PathVariable Long registrationId) {
        return ResponseEntity.ok(service.detail(registrationId));
    }

    @PatchMapping("/{registrationId}/status")
    public ResponseEntity<AdminBookingDetail> setStatus(@PathVariable Long registrationId,
                                                        @Valid @RequestBody SetStatusRequest request,
                                                        @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(service.setStatus(registrationId, request.status(), request.reason(), me.userId()));
    }

    @PostMapping("/{registrationId}/refund")
    public ResponseEntity<AdminBookingDetail> refund(@PathVariable Long registrationId,
                                                     @Valid @RequestBody(required = false) RefundRequest request,
                                                     @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(service.refund(registrationId, request == null ? null : request.reason(), me.userId()));
    }
}
