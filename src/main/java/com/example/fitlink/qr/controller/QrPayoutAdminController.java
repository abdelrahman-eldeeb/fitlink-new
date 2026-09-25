package com.example.fitlink.qr.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.qr.dto.QrDtos.PayoutResponse;
import com.example.fitlink.qr.service.QrPayoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin's Send money. Under {@code /api/admin/**}, so ADMIN by route rule in
 * SecurityConfig — no other role reaches it. Whether a given payout may be sent
 * is QrPayoutService's decision, made again on every send.
 */
@RestController
@RequestMapping("/api/admin/payouts")
@RequiredArgsConstructor
public class QrPayoutAdminController {

    private final QrPayoutService payoutService;

    @GetMapping
    public ResponseEntity<List<PayoutResponse>> queue() {
        return ResponseEntity.ok(payoutService.queue());
    }

    /**
     * {@code share}: COACH ("Send to coach"), GYM ("Send to gym"), or ALL (the
     * default — both). Each share goes once; the server decides, not the button.
     */
    @PostMapping("/payments/{paymentId}/send")
    public ResponseEntity<PayoutResponse> sendPayment(@PathVariable Long paymentId,
                                                      @RequestParam(required = false) QrPayoutService.Share share,
                                                      @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.sendPayment(paymentId, me.userId(), share));
    }

    @PostMapping("/memberships/{membershipId}/send")
    public ResponseEntity<PayoutResponse> sendMembership(@PathVariable Long membershipId,
                                                         @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.sendMembership(membershipId, me.userId()));
    }
}
