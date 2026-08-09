package com.example.fitlink.penalty.controller;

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

    private final PenaltyService penaltyService;

    @GetMapping("/charges")
    public ResponseEntity<List<PenaltyChargeResponse>> listCharges(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(penaltyService.listForClient(clientProfileId));
    }

    /** Simulated payment — flips unpaid charges to paid and zeroes the balance. */
    @PostMapping("/pay")
    public ResponseEntity<PenaltyBalanceResponse> payOff(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(penaltyService.payOff(clientProfileId));
    }
}

/** US-62b — a gym's own class-deactivation penalty history. */
@RestController
@RequestMapping("/api/gyms/{gymId}/penalty")
@RequiredArgsConstructor
class GymPenaltyController {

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
    public ResponseEntity<PenaltyBalanceResponse> payOff(@PathVariable Long gymId) {
        return ResponseEntity.ok(penaltyService.payOffGym(gymId));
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
    public ResponseEntity<PenaltyBalanceResponse> payOff(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(penaltyService.payOffCoach(coachProfileId));
    }

    @PostMapping("/redeem")
    public ResponseEntity<PenaltyBalanceResponse> redeem(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(penaltyService.redeemCoachCredit(coachProfileId));
    }
}
