package com.example.fitlink.penalty.controller;

import jakarta.validation.Valid;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyBalanceResponse;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyChargeResponse;
import com.example.fitlink.penalty.service.PenaltyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clients/{clientProfileId}/penalty")
@RequiredArgsConstructor
public class PenaltyController {

    private final com.example.fitlink.payment.service.CardPaymentGate cardPaymentGate;
    private final PenaltyService penaltyService;

    @GetMapping("/charges")
    public ResponseEntity<List<PenaltyChargeResponse>> listCharges(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(penaltyService.listForClient(clientProfileId));
    }

    /** Simulated payment — flips unpaid charges to paid and zeroes the balance. */
    @PostMapping("/pay")
    public ResponseEntity<PenaltyBalanceResponse> payOff(
            @PathVariable Long clientProfileId, @Valid @RequestBody PayPenaltyRequest request) {
        request.requireVisa();
        // SA-09: the reference is the caller's word until a gateway checks it.
        cardPaymentGate.requireAvailable();
        return ResponseEntity.ok(penaltyService.payOff(clientProfileId, request.paymobTransactionId()));
    }

    /** Simulated cash-out of a positive credit balance, as coaches and gyms
     *  already have. Same path shape, so all three read alike. */
    @PostMapping("/redeem")
    public ResponseEntity<PenaltyBalanceResponse> redeem(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(penaltyService.redeemClientCredit(clientProfileId));
    }
}

/** US-62b — a gym's own class-deactivation penalty history. */
@RestController
@RequestMapping("/api/gyms/{gymId}/penalty")
@RequiredArgsConstructor
class GymPenaltyController {

    private final com.example.fitlink.payment.service.CardPaymentGate cardPaymentGate;
    private final PenaltyService penaltyService;

    @GetMapping("/charges")
    public ResponseEntity<List<PenaltyChargeResponse>> listCharges(@PathVariable Long gymId) {
        return ResponseEntity.ok(penaltyService.listForGym(gymId));
    }

    @GetMapping("/balance")
    public ResponseEntity<PenaltyBalanceResponse> getBalance(@PathVariable Long gymId) {
        return ResponseEntity.ok(penaltyService.getGymBalance(gymId));
    }

    /** Late-cancellation fees this gym was compensated with. */
    @GetMapping("/compensation")
    public ResponseEntity<List<PenaltyChargeResponse>> listCompensation(@PathVariable Long gymId) {
        return ResponseEntity.ok(penaltyService.listCompensationForGym(gymId));
    }

    /** Simulated cash-out of a positive credit balance. */
    /** Settle what this gym owes, so its blocked actions unblock. */
    @PostMapping("/pay")
    public ResponseEntity<PenaltyBalanceResponse> payOff(
            @PathVariable Long gymId, @Valid @RequestBody PayPenaltyRequest request) {
        request.requireVisa();
        // SA-09: the reference is the caller's word until a gateway checks it.
        cardPaymentGate.requireAvailable();
        return ResponseEntity.ok(penaltyService.payOffGym(gymId, request.paymobTransactionId()));
    }

    @PostMapping("/redeem")
    public ResponseEntity<PenaltyBalanceResponse> redeem(@PathVariable Long gymId) {
        return ResponseEntity.ok(penaltyService.redeemGymCredit(gymId));
    }
}

/** US-58a — a coach's own cancellation-penalty history. */
@RestController
@RequestMapping("/api/coaches/{coachProfileId}/penalty")
@RequiredArgsConstructor
class CoachPenaltyController {

    private final com.example.fitlink.payment.service.CardPaymentGate cardPaymentGate;
    private final PenaltyService penaltyService;

    @GetMapping("/charges")
    public ResponseEntity<List<PenaltyChargeResponse>> listCharges(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(penaltyService.listForCoach(coachProfileId));
    }

    @GetMapping("/balance")
    public ResponseEntity<PenaltyBalanceResponse> getBalance(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(penaltyService.getCoachBalance(coachProfileId));
    }

    /** Late-cancellation fees this coach was compensated with. */
    @GetMapping("/compensation")
    public ResponseEntity<List<PenaltyChargeResponse>> listCompensation(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(penaltyService.listCompensationForCoach(coachProfileId));
    }

    /** Simulated cash-out of a positive credit balance. */
    /** Settle what this coach owes, so their blocked actions unblock. */
    @PostMapping("/pay")
    public ResponseEntity<PenaltyBalanceResponse> payOff(
            @PathVariable Long coachProfileId, @Valid @RequestBody PayPenaltyRequest request) {
        request.requireVisa();
        // SA-09: the reference is the caller's word until a gateway checks it.
        cardPaymentGate.requireAvailable();
        return ResponseEntity.ok(penaltyService.payOffCoach(coachProfileId, request.paymobTransactionId()));
    }

    @PostMapping("/redeem")
    public ResponseEntity<PenaltyBalanceResponse> redeem(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(penaltyService.redeemCoachCredit(coachProfileId));
    }
}

/**
 * Settling a penalty is a real payment, so it needs a real payment method.
 *
 * Card only: cash has nobody to hand it to (the debt is owed to the platform,
 * not to a coach or gym), and letting credit clear it would be circular — the
 * credit balance is the debt.
 */
record PayPenaltyRequest(@jakarta.validation.constraints.NotBlank(message = "Choose how to pay.") String paymentMethod,
                         String paymobTransactionId) {

    /**
     * A settlement is a card charge like any other purchase here, so it needs
     * both the method and the transaction the gateway returned. Without the
     * reference there is nothing to reconcile the charge against later.
     */
    void requireVisa() {
        if (paymentMethod == null || !paymentMethod.equalsIgnoreCase("VISA")) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "Penalties can only be settled by card.");
        }
        if (paymobTransactionId == null || paymobTransactionId.isBlank()) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "A card transaction reference is required to settle a penalty.");
        }
    }
}
