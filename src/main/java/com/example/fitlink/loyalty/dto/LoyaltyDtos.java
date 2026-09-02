package com.example.fitlink.loyalty.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

public final class LoyaltyDtos {
    private LoyaltyDtos() {}

    public record CreateLoyaltyPerkRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 500) String description,
            @NotNull @Positive Integer pointCost,
            @Positive Integer redemptionLimit,
            @NotBlank String scope,
            Long coachProfileId,
            Long gymId
    ) {}

    public record LoyaltyPerkResponse(
            Long id,
            String name,
            String description,
            Integer pointCost,
            Integer redemptionLimit,
            String scope,
            Long coachProfileId,
            String coachName,
            Long gymId,
            String gymName,
            Boolean isActive,
            Long redemptionCount,
            LocalDateTime createdAt
    ) {}

    public record LoyaltyPerkRedemptionResponse(
            Long id, Long perkId, String perkName, Integer pointsSpent, LocalDateTime redeemedAt
    ) {}

    public record PerkAnalyticsResponse(
            Long perkId, String perkName, Integer pointCost, Integer redemptionLimit,
            Long redemptionCount, List<RedeemerResponse> redeemers
    ) {}

    public record RedeemerResponse(
            Long clientProfileId, String clientFullName, LocalDateTime redeemedAt
    ) {}
}
