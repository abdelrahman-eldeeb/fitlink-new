package com.example.fitlink.promo.controller;

import com.example.fitlink.promo.dto.PromoDtos.PromoCodeValidationResponse;
import com.example.fitlink.promo.dto.PromoDtos.PromoUsageStatsResponse;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.service.PromoRedemptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PromoRedemptionController {

    private final PromoRedemptionService promoRedemptionService;

    /** US-17 — client-facing live "Apply" preview. */
    @PostMapping("/api/promo-codes/validate")
    public ResponseEntity<PromoCodeValidationResponse> validate(@RequestBody ValidatePromoCodeRequest request) {
        return ResponseEntity.ok(promoRedemptionService.validate(request));
    }

    /** US-18b */
    @GetMapping("/api/admin/promo-codes/{promoCodeId}/usage")
    public ResponseEntity<PromoUsageStatsResponse> getUsageStats(@PathVariable Long promoCodeId) {
        return ResponseEntity.ok(promoRedemptionService.getUsageStats(promoCodeId));
    }

    @GetMapping("/api/admin/promo-codes/usage")
    public ResponseEntity<List<PromoUsageStatsResponse>> getAllUsageStats() {
        return ResponseEntity.ok(promoRedemptionService.getAllUsageStats());
    }
}
