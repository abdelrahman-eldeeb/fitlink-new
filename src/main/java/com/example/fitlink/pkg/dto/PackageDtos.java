package com.example.fitlink.pkg.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PackageDtos {
    private PackageDtos() {}

    public record CreateCoachPackageRequest(
            String name,
            String packageType,     // "SESSION_COUNT" | "TIME_BASED"
            Integer sessionCount,   // set for SESSION_COUNT
            Integer durationDays,   // set for TIME_BASED
            BigDecimal price,
            Boolean isOnline
    ) {}

    public record CoachPackageResponse(
            Long id,
            Long coachProfileId,
            String name,
            String packageType,
            Integer sessionCount,
            Integer durationDays,
            BigDecimal price,
            Boolean isOnline,
            Boolean isActive
    ) {}

    public record PurchasePackageRequest(Long clientProfileId, Long coachPackageId, String promoCode) {}

    public record ClientPackageResponse(
            Long id,
            Long coachPackageId,
            String packageName,
            String packageType,
            Long coachProfileId,
            String coachName,
            Integer sessionsRemaining,
            LocalDateTime expiresAt,
            LocalDateTime purchasedAt,
            BigDecimal pricePaid,
            Boolean isOnline
    ) {}

    public record PackageCancellationDecisionRequest(String decision) {} // "RETURN" | "CONSUME"

    public record PackageCancellationDecisionResponse(
            Long id,
            Long bookingId,
            Long clientPackageId,
            String clientName,
            String decision,
            LocalDateTime createdAt
    ) {}
}
