package com.example.fitlink.promo.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PromoDtos {
    private PromoDtos() {}

    public record CreatePromoCodeRequest(
            String code,
            String discountType,
            BigDecimal discountValue,
            String scope,
            Long coachProfileId,
            Long gymId,
            LocalDateTime expiresAt
    ) {}

    public record PromoCodeResponse(
            Long id,
            String code,
            String discountType,
            BigDecimal discountValue,
            String scope,
            Long coachProfileId,
            String coachName,
            Long gymId,
            String gymName,
            LocalDateTime expiresAt,
            Boolean isActive,
            LocalDateTime createdAt
    ) {}

    public record ValidatePromoCodeRequest(
            String code,
            Long coachProfileId,
            Long gymId,
            BigDecimal amount,
            Long clientProfileId
    ) {}

    public record PromoCodeValidationResponse(
            boolean valid,
            BigDecimal discountAmount,
            BigDecimal finalAmount,
            String message
    ) {}

    public record PromoUsageStatsResponse(
            Long promoCodeId,
            String code,
            long redemptionCount,
            BigDecimal totalDiscountGiven
    ) {}
}
