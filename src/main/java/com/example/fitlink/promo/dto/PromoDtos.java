package com.example.fitlink.promo.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PromoDtos {
    private PromoDtos() {}

    public record CreatePromoCodeRequest(
            @NotBlank(message = "Enter a promo code.")
            @Size(max = 50, message = "A promo code can be at most 50 characters.") String code,
            @NotBlank(message = "Choose a discount type.") String discountType,
            // A negative or zero discount is not a discount. The schema stores
            // numeric(10,2), so the scale bound matches the column. The 100%
            // ceiling on a percentage depends on discountType, so it lives in
            // PromoCodeServiceImpl.
            @NotNull(message = "Enter a discount.")
            @DecimalMin(value = "0.0", inclusive = false, message = "A discount must be more than 0.")
            @Digits(integer = 8, fraction = 2,
                    message = "A discount can have at most 8 digits and 2 decimal places.") BigDecimal discountValue,
            @NotBlank(message = "Choose a scope.") String scope,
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
            @NotBlank(message = "Enter a promo code.")
            @Size(max = 50, message = "A promo code can be at most 50 characters.") String code,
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
