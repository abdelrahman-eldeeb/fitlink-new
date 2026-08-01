package com.example.fitlink.membership.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class MembershipDtos {
    private MembershipDtos() {}

    public record CreateMembershipTierRequest(
            String name,
            BigDecimal price,
            Integer durationDays,
            String description,
            /** Null for a general tier; set to bind the tier to one coach. */
            Long coachProfileId
    ) {}

    public record MembershipTierResponse(
            Long id,
            Long gymId,
            String name,
            BigDecimal price,
            Integer durationDays,
            String description,
            Boolean isActive,
            /** Null when the tier covers any of the gym's coaches. */
            Long coachProfileId,
            String coachName
    ) {}

    public record PurchaseMembershipRequest(Long clientProfileId, Long membershipTierId, String promoCode,
            /** "VISA" | "CASH". Defaults to VISA when omitted. */
            String paymentMethod) {}

    public record ClientMembershipResponse(
            Long id,
            Long membershipTierId,
            String tierName,
            Long gymId,
            String gymName,
            LocalDateTime startsAt,
            LocalDateTime expiresAt,
            BigDecimal pricePaid,
            LocalDateTime purchasedAt,
            /** "VISA" | "CASH", null on purchases predating the choice. */
            String paymentMethod,
            /** "PENDING" | "CONFIRMED" | "REJECTED" — cash starts PENDING. */
            String paymentConfirmationStatus
    ) {}

    /** Gym-facing view of who bought which of its membership tiers. */
    public record GymMembershipPurchaseResponse(
            Long id,
            Long clientProfileId,
            String clientFullName,
            Long membershipTierId,
            String tierName,
            LocalDateTime startsAt,
            LocalDateTime expiresAt,
            BigDecimal pricePaid,
            LocalDateTime purchasedAt
    ) {}
}
