package com.example.fitlink.promo.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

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
            // Who the code is for: PLATFORM, CLIENT_LIST, COACH or GYM. CLIENT
            // (a referral welcome code) is minted by the referral flow only.
            @NotBlank(message = "Choose a scope.") String scope,
            Long coachProfileId,
            Long gymId,
            LocalDateTime expiresAt,
            // How many times one client may use the code. Omitted means 1, the
            // phase_ap default, so a caller that predates this field still makes
            // a once-per-client code rather than an unlimited one.
            @Min(value = 1, message = "Uses per client must be at least 1.") Integer maxPerClient,
            // true = no per-client limit (owner decision 2026-09-18). Explicit
            // rather than a null maxPerClient, which already means "default 1".
            Boolean unlimitedPerClient,
            // phase_ay — the clients a CLIENT_LIST code is for; required there,
            // refused on every other scope.
            List<Long> clientProfileIds
    ) {}

    /** The admin changing an existing code's per-client limit: a number, or
     *  {@code unlimitedPerClient: true} — exactly one of the two. Lowering it
     *  below what a client has already used just stops their further uses. */
    public record UpdateMaxPerClientRequest(
            @Min(value = 1, message = "Uses per client must be at least 1.") Integer maxPerClient,
            Boolean unlimitedPerClient
    ) {}

    /** One row of the admin's audience picker: a client, coach or gym. {@code detail}
     *  tells two people of the same name apart — an email, or a gym's city. */
    public record AudienceOption(Long id, String name, String detail) {}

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
            LocalDateTime createdAt,
            // Null = unlimited.
            Integer maxPerClient,
            // phase_ay — set for CLIENT_LIST, in the same order; empty otherwise.
            List<Long> clientProfileIds,
            List<String> clientNames,
            // A CLIENT (referral) code's one owner, so the list can say whose.
            String ownerClientName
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
            String message,
            // Set when the client app should show its own translated text rather
            // than the English message: "PER_CLIENT_LIMIT" (no uses left),
            // "NOT_FOR_CLIENT" (the code is for other clients), "WRONG_COACH" /
            // "WRONG_GYM" (the code is for a coach or gym this purchase is not).
            String reason
    ) {}

    public record PromoUsageStatsResponse(
            Long promoCodeId,
            String code,
            // Uses still spent; a use a cancellation gave back is not one.
            long redemptionCount,
            BigDecimal totalDiscountGiven,
            long usesReturned
    ) {}
}
