package com.example.fitlink.loyalty.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

public final class LoyaltyDtos {
    private LoyaltyDtos() {}

    public record CreateLoyaltyPerkRequest(
            @NotBlank(message = "Perk name is required.")
            @Size(max = 150, message = "A perk name can be at most 150 characters.") String name,
            @Size(max = 500, message = "A description can be at most 500 characters.") String description,
            @NotNull(message = "Enter a point cost.")
            @Positive(message = "Point cost must be a positive number.") Integer pointCost,
            @Positive(message = "A redemption limit must be at least 1.") Integer redemptionLimit,
            @NotBlank(message = "Choose a scope.") String scope,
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
