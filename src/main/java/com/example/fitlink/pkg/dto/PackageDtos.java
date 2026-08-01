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

    /** randomCoach — client picked "Random" instead of this specific package's
     *  coach; the purchase still uses coachPackageId's price/session-count as
     *  the template, but the gym needs to confirm/assign the coach afterward. */
    public record PurchasePackageRequest(Long clientProfileId, Long coachPackageId, String promoCode,
            Boolean randomCoach,
            /** "VISA" | "CASH". Defaults to VISA when omitted. */
            String paymentMethod) {}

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
            Boolean isOnline,
            Boolean coachAssignmentPending,
            /** "VISA" | "CASH", null on purchases predating the choice. */
            String paymentMethod,
            /** "PENDING" | "CONFIRMED" | "REJECTED" — cash starts PENDING. */
            String paymentConfirmationStatus,
            /** Who bought it — the coach/gym needs this to confirm a cash payment. */
            Long clientProfileId,
            String clientName
    ) {}

    public record AssignPackageCoachRequest(Long coachPackageId) {}

    /** Coach-facing view of who's currently holding one of their packages. */
    public record CoachPackageClientResponse(
            Long id,
            Long clientProfileId,
            String clientFullName,
            Long coachPackageId,
            String packageName,
            String packageType,
            Integer sessionsRemaining,
            LocalDateTime expiresAt,
            LocalDateTime purchasedAt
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
