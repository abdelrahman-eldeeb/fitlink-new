package com.example.fitlink.promo.controller;

import jakarta.validation.Valid;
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
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /**
     * US-17 — client-facing live "Apply" preview.
     *
     * <p>coachProfileId and gymId here name the <em>target</em> of the code, not
     * the caller, and stay as they are. clientProfileId is the caller, and
     * decides per-client redemption limits — passing someone else's told you
     * whether they had already used a code. Read-only, so the mildest of these,
     * but it costs nothing to pin.
     */
    @PostMapping("/api/promo-codes/validate")
    public ResponseEntity<PromoCodeValidationResponse> validate(@Valid @RequestBody ValidatePromoCodeRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.ok(promoRedemptionService.validate(new ValidatePromoCodeRequest(
                request.code(), request.coachProfileId(), request.gymId(), request.amount(), client)));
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
