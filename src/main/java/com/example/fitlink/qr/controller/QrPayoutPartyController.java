package com.example.fitlink.qr.controller;

import com.example.fitlink.qr.dto.QrDtos.WaitingPayoutResponse;
import com.example.fitlink.qr.service.QrPayoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The payee's side of Send money: what admin credit is holding for this coach
 * or gym, and whether it is waiting on a scan or only on admin. Read-only.
 *
 * <p>No explicit ownership check here: {@code payouts} is in neither of
 * OwnershipGuard's public-read allowlists nor the affiliated-gym one, so both
 * paths belong to the owner alone — a client, another coach, and a coach's own
 * gym are all refused.
 */
@RestController
@RequiredArgsConstructor
public class QrPayoutPartyController {

    private final QrPayoutService payoutService;

    @GetMapping("/api/coaches/{coachProfileId}/payouts/waiting")
    public ResponseEntity<List<WaitingPayoutResponse>> waitingForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(payoutService.waitingForCoach(coachProfileId));
    }

    @GetMapping("/api/gyms/{gymId}/payouts/waiting")
    public ResponseEntity<List<WaitingPayoutResponse>> waitingForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(payoutService.waitingForGym(gymId));
    }
}
