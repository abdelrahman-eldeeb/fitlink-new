package com.example.fitlink.qr.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.payment.dto.FinanceDtos.PayoutEventPage;
import com.example.fitlink.payment.service.PayoutEventService;
import com.example.fitlink.qr.dto.QrDtos.ClientPayoutRequest;
import com.example.fitlink.qr.dto.QrDtos.PayoutActionRequest;
import com.example.fitlink.qr.dto.QrDtos.PayoutResponse;
import com.example.fitlink.qr.service.QrPayoutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin's Send money. Under {@code /api/admin/**}, so ADMIN by route rule in
 * SecurityConfig — no other role reaches it. Whether a given payout may be sent,
 * held, released or returned to the client is QrPayoutService's decision, made
 * again on every request; nothing on the admin's screen is trusted.
 *
 * <p>No endpoint takes an amount for a coach or gym: a send pays the stored
 * share, whole. The only amount admin types is Send to client, capped by the
 * server at what FitLink still holds.
 */
@RestController
@RequestMapping("/api/admin/payouts")
@RequiredArgsConstructor
public class QrPayoutAdminController {

    private final QrPayoutService payoutService;
    private final PayoutEventService payoutEventService;

    @GetMapping
    public ResponseEntity<List<PayoutResponse>> queue() {
        return ResponseEntity.ok(payoutService.queue());
    }

    /**
     * {@code share}: COACH ("Send to coach"), GYM ("Send to gym"), or ALL (the
     * default — both). Each share goes once; the server decides, not the button.
     * Sending a booking or class place before it is COMPLETED is allowed and is
     * recorded as an override, with the optional reason.
     */
    @PostMapping("/payments/{paymentId}/send")
    public ResponseEntity<PayoutResponse> sendPayment(@PathVariable Long paymentId,
                                                      @RequestParam(required = false) QrPayoutService.Share share,
                                                      @Valid @RequestBody(required = false) PayoutActionRequest request,
                                                      @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.sendPayment(paymentId, me.userId(), share, reason(request)));
    }

    @PostMapping("/memberships/{membershipId}/send")
    public ResponseEntity<PayoutResponse> sendMembership(@PathVariable Long membershipId,
                                                         @Valid @RequestBody(required = false) PayoutActionRequest request,
                                                         @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.sendMembership(membershipId, me.userId(), reason(request)));
    }

    @PostMapping("/payments/{paymentId}/hold")
    public ResponseEntity<PayoutResponse> holdPayment(@PathVariable Long paymentId,
                                                      @RequestParam(required = false) QrPayoutService.Share share,
                                                      @Valid @RequestBody(required = false) PayoutActionRequest request,
                                                      @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.holdPayment(paymentId, share, reason(request), me.userId()));
    }

    @PostMapping("/payments/{paymentId}/release-hold")
    public ResponseEntity<PayoutResponse> releasePayment(@PathVariable Long paymentId,
                                                         @RequestParam(required = false) QrPayoutService.Share share,
                                                         @Valid @RequestBody(required = false) PayoutActionRequest request,
                                                         @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.releasePayment(paymentId, share, reason(request), me.userId()));
    }

    @PostMapping("/memberships/{membershipId}/hold")
    public ResponseEntity<PayoutResponse> holdMembership(@PathVariable Long membershipId,
                                                         @Valid @RequestBody(required = false) PayoutActionRequest request,
                                                         @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.holdMembership(membershipId, reason(request), me.userId()));
    }

    @PostMapping("/memberships/{membershipId}/release-hold")
    public ResponseEntity<PayoutResponse> releaseMembership(@PathVariable Long membershipId,
                                                            @Valid @RequestBody(required = false) PayoutActionRequest request,
                                                            @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.releaseMembership(membershipId, reason(request), me.userId()));
    }

    /** Up to what FitLink still holds of the payment, back to the client. */
    @PostMapping("/payments/{paymentId}/send-to-client")
    public ResponseEntity<PayoutResponse> sendPaymentToClient(@PathVariable Long paymentId,
                                                              @Valid @RequestBody ClientPayoutRequest request,
                                                              @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.sendPaymentToClient(paymentId, request.amount(), request.reason(),
                me.userId()));
    }

    @PostMapping("/memberships/{membershipId}/send-to-client")
    public ResponseEntity<PayoutResponse> sendMembershipToClient(@PathVariable Long membershipId,
                                                                 @Valid @RequestBody ClientPayoutRequest request,
                                                                 @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(payoutService.sendMembershipToClient(membershipId, request.amount(),
                request.reason(), me.userId()));
    }

    /** Every admin payout action, newest first (payout_events). */
    @GetMapping("/events")
    public ResponseEntity<PayoutEventPage> events(@RequestParam(required = false) String action,
                                                  @RequestParam(required = false) String source,
                                                  @RequestParam(required = false) Boolean override,
                                                  @RequestParam(required = false) Long paymentId,
                                                  @RequestParam(required = false) Long membershipId,
                                                  @RequestParam(required = false) String state,
                                                  @RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(payoutEventService.list(
                new PayoutEventService.Filter(action, source, override, paymentId, membershipId, state), page, size));
    }

    private static String reason(PayoutActionRequest request) {
        return request == null ? null : request.reason();
    }
}
