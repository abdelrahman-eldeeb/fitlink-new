package com.example.fitlink.payment.controller;

import com.example.fitlink.payment.service.CashPaymentService;
import com.example.fitlink.payment.service.PendingCashPaymentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Outstanding cash for sessions and classes.
 *
 * Paths mirror the package equivalents (/package-payments/pending) so the three
 * cash surfaces read the same way.
 */
@RestController
@RequiredArgsConstructor
public class CashPaymentController {

    private final CashPaymentService cashPaymentService;

    /** Cash sessions awaiting this coach's confirmation that they were paid. */
    @GetMapping("/api/coaches/{coachProfileId}/session-payments/pending")
    public ResponseEntity<List<PendingCashPaymentResponse>> pendingSessionsForCoach(
            @PathVariable Long coachProfileId) {
        return ResponseEntity.ok(cashPaymentService.listPendingSessionsForCoach(coachProfileId));
    }

    /** Same, for a gym settling cash on behalf of its affiliated coaches. */
    @GetMapping("/api/gyms/{gymId}/session-payments/pending")
    public ResponseEntity<List<PendingCashPaymentResponse>> pendingSessionsForGym(
            @PathVariable Long gymId) {
        return ResponseEntity.ok(cashPaymentService.listPendingSessionsForGym(gymId));
    }

    /** Cash class registrations awaiting this gym's confirmation. */
    @GetMapping("/api/gyms/{gymId}/class-payments/pending")
    public ResponseEntity<List<PendingCashPaymentResponse>> pendingClassesForGym(
            @PathVariable Long gymId) {
        return ResponseEntity.ok(cashPaymentService.listPendingClassesForGym(gymId));
    }

    @PatchMapping("/api/bookings/{bookingId}/payment/confirm")
    public ResponseEntity<PendingCashPaymentResponse> confirmSession(@PathVariable Long bookingId) {
        return ResponseEntity.ok(cashPaymentService.confirmSession(bookingId));
    }

    @PatchMapping("/api/bookings/{bookingId}/payment/reject")
    public ResponseEntity<PendingCashPaymentResponse> rejectSession(@PathVariable Long bookingId) {
        return ResponseEntity.ok(cashPaymentService.rejectSession(bookingId));
    }

    @PatchMapping("/api/class-registrations/{registrationId}/payment/confirm")
    public ResponseEntity<PendingCashPaymentResponse> confirmClass(@PathVariable Long registrationId) {
        return ResponseEntity.ok(cashPaymentService.confirmClass(registrationId));
    }

    @PatchMapping("/api/class-registrations/{registrationId}/payment/reject")
    public ResponseEntity<PendingCashPaymentResponse> rejectClass(@PathVariable Long registrationId) {
        return ResponseEntity.ok(cashPaymentService.rejectClass(registrationId));
    }
}
