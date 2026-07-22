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

    @GetMapping
    public ResponseEntity<PenaltyBalanceResponse> getBalance(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(penaltyService.getBalance(clientProfileId));
    }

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
