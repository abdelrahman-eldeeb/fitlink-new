package com.example.fitlink.membership.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class MembershipDtos {
    private MembershipDtos() {}

    public record CreateMembershipTierRequest(
            String name,
            BigDecimal price,
            Integer durationDays,
            String description
    ) {}

    public record MembershipTierResponse(
            Long id,
            Long gymId,
            String name,
            BigDecimal price,
            Integer durationDays,
            String description,
            Boolean isActive
    ) {}

    public record PurchaseMembershipRequest(Long clientProfileId, Long membershipTierId, String promoCode) {}

    public record ClientMembershipResponse(
            Long id,
            Long membershipTierId,
            String tierName,
            Long gymId,
            String gymName,
            LocalDateTime startsAt,
            LocalDateTime expiresAt,
            BigDecimal pricePaid,
            LocalDateTime purchasedAt
    ) {}
}
