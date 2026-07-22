package com.example.fitlink.promo.service;

import com.example.fitlink.promo.dto.PromoDtos.PromoCodeValidationResponse;
import com.example.fitlink.promo.dto.PromoDtos.PromoUsageStatsResponse;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.model.PromoContextType;

import java.math.BigDecimal;
import java.util.List;

public interface PromoRedemptionService {

    /** Live "Apply" preview — checks active/not-expired/scope-match, does NOT persist. */
    PromoCodeValidationResponse validate(ValidatePromoCodeRequest request);

    /** Re-validates, records the redemption, and returns the discounted amount.
     *  Called at final checkout, never at preview time — a code could expire between
     *  the two, so the discount is never trusted from the preview call. */
    BigDecimal redeem(String code, Long clientProfileId, PromoContextType contextType,
                       Long contextId, Long coachProfileId, Long gymId, BigDecimal originalAmount);

    PromoUsageStatsResponse getUsageStats(Long promoCodeId);

    List<PromoUsageStatsResponse> getAllUsageStats();
}
