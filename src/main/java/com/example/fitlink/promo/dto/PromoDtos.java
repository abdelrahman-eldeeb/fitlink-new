package com.example.fitlink.promo.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PromoDtos {
    private PromoDtos() {}

    public record CreatePromoCodeRequest(
            @NotBlank @Size(max = 50) String code,
            @NotBlank String discountType,
            // A negative or zero discount is not a discount. The schema stores
            // numeric(10,2), so the scale bound matches the column.
            @NotNull @DecimalMin(value = "0.0", inclusive = false)
            @Digits(integer = 8, fraction = 2) BigDecimal discountValue,
            @NotBlank String scope,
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
            @NotBlank @Size(max = 50) String code,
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
