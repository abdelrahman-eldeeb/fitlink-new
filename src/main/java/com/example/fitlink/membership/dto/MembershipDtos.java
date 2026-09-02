package com.example.fitlink.membership.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class MembershipDtos {
    private MembershipDtos() {}

    /** A membership is gym-wide — it is never bound to one coach. */
    public record CreateMembershipTierRequest(
            String name,
            BigDecimal price,
            Integer durationDays,
            String description,
            /** Whether the tier covers the gym's classes too. Null = false. */
            Boolean includesClasses
    ) {}

    public record MembershipTierResponse(
            Long id,
            Long gymId,
            String name,
            BigDecimal price,
            Integer durationDays,
            String description,
            Boolean isActive,
            Boolean includesClasses
    ) {}

    public record PurchaseMembershipRequest(@NotNull Long clientProfileId, @NotNull Long membershipTierId, String promoCode,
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
            String paymentConfirmationStatus,
            /** Copied off the tier so the client app can tell whether this
             *  membership covers a class without fetching the tier separately. */
            Boolean includesClasses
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
