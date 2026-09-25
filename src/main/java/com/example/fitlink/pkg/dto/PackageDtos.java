package com.example.fitlink.pkg.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PackageDtos {
    private PackageDtos() {}

    /** Shared by the coach's own create and the gym placing one for its coach.
     *  Before 2026-09-15 only the session count or duration was checked, so a
     *  0 EGP package could be created from the screen and a blank name or a
     *  negative price through the API (HANDOFF §0.0). A package is always
     *  sold: free access is what a 100% promo code is for. */
    public record CreateCoachPackageRequest(
            @NotBlank(message = "Give the package a name.")
            @Size(max = 150, message = "A package name can be at most 150 characters.")
            String name,
            @NotBlank(message = "Choose whether the package is a number of sessions or a period of time.")
            @Pattern(regexp = "SESSION_COUNT|TIME_BASED",
                    message = "Package type must be SESSION_COUNT or TIME_BASED.")
            String packageType,     // "SESSION_COUNT" | "TIME_BASED"
            @Positive(message = "A package needs at least 1 session.")
            Integer sessionCount,   // set for SESSION_COUNT
            @Positive(message = "A package has to last at least 1 day.")
            Integer durationDays,   // set for TIME_BASED
            @NotNull(message = "Set a price for the package.")
            @DecimalMin(value = "0.0", inclusive = false, message = "A package's price must be more than 0 EGP.")
            @Digits(integer = 8, fraction = 2,
                    message = "A price can have at most 8 digits before the decimal point and 2 after.")
            BigDecimal price,
            /** "IN_PERSON" | "ONLINE" | "BOTH". BOTH is independent coaches
             *  only — see PackageDelivery. */
            String deliveryMode,
            /** Legacy, superseded by deliveryMode. Still read when deliveryMode
             *  is absent, so a client that has not been updated keeps working;
             *  it cannot express BOTH. */
            Boolean isOnline,
            /** Requires an approved nutrition certification; defaults to false. */
            Boolean includesDietPlan
    ) {}

    public record CoachPackageResponse(
            Long id,
            Long coachProfileId,
            String name,
            String packageType,
            Integer sessionCount,
            Integer durationDays,
            BigDecimal price,
            /** "IN_PERSON" | "ONLINE" | "BOTH". */
            String deliveryMode,
            /** Legacy: true only for an ONLINE package. A BOTH package reports
             *  false here, so a client reading only this field understates what
             *  it covers rather than overstating it. */
            Boolean isOnline,
            Boolean isActive,
            Boolean includesDietPlan
    ) {}

    /** randomCoach — client picked "Random" instead of this specific package's
     *  coach; the purchase still uses coachPackageId's price/session-count as
     *  the template, but the gym needs to confirm/assign the coach afterward. */
    public record PurchasePackageRequest(
            @NotNull(message = "A client profile is required.") Long clientProfileId,
            @NotNull(message = "Choose a package.") Long coachPackageId,
            String promoCode,
            Boolean randomCoach,
            /** "VISA" | "TOKENS". Defaults to VISA when omitted; "CASH" is refused. */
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
            /** "IN_PERSON" | "ONLINE" | "BOTH", off the package that was bought. */
            String deliveryMode,
            /** Legacy — see CoachPackageResponse.isOnline. */
            Boolean isOnline,
            Boolean coachAssignmentPending,
            /** "VISA" | "TOKENS" ("CASH" on historical purchases), null on purchases predating the choice. */
            String paymentMethod,
            /** "CONFIRMED" for every new purchase; "PENDING" | "REJECTED" only on historical cash ones. */
            String paymentConfirmationStatus,
            /** Who bought it — the coach/gym needs this to confirm a cash payment. */
            Long clientProfileId,
            String clientName,
            /** Whether this purchase entitles the client to request diet plans. */
            Boolean includesDietPlan,
            /** Session-count only (null for time-based): what was bought, what
             *  completed sessions took, what is booked or waiting for the coach,
             *  and what is not yet used. sessionsRemaining above stays "left to
             *  book" = sessionsLeft - sessionsReserved. */
            Integer sessionsPurchased,
            Integer sessionsUsed,
            Integer sessionsReserved,
            Integer sessionsLeft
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
            /** What the package started with, so "how much is left" can be read
             *  as a fraction rather than a bare number. Null on a time-based
             *  package, which has no session tally at all. */
            Integer sessionCount,
            Integer sessionsRemaining,
            LocalDateTime expiresAt,
            LocalDateTime purchasedAt,
            /** Whether the coach's link to this client's profile will open —
             *  not for a cash sale they turned down, unless the client is
             *  theirs through something else. */
            Boolean clientProfileReachable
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

    /** A walk-in on a package pass (phase_bs). */
    public record PackageVisitResponse(
            Long id,
            Long clientPackageId,
            String packageName,
            String packageType,
            Long clientProfileId,
            String clientName,
            /** ATTENDED | COMPLETED | CANCELLED */
            String status,
            java.time.LocalDateTime attendedAt,
            java.time.LocalDateTime completedAt,
            Boolean sessionUsed,
            Integer pointsAwarded,
            /** Session-count package, still ATTENDED: the coach can complete it. */
            Boolean awaitingCompletion
    ) {}

    /** One line of a package's history: a booked session or a walk-in. */
    public record PackageUsageEntry(
            /** BOOKING | VISIT */
            String kind,
            Long id,
            java.time.LocalDateTime at,
            /** Booking: its lifecycle (UPCOMING … COMPLETED, CANCELLED, NO_SHOW).
             *  Visit: ATTENDED | COMPLETED | CANCELLED. */
            String status,
            Boolean attended,
            Boolean sessionUsed,
            Integer pointsAwarded
    ) {}

    /** What the client sees about one package's use (brief §40). */
    public record PackageUsageResponse(
            Long clientPackageId,
            String packageName,
            String packageType,
            java.time.LocalDateTime startsAt,
            java.time.LocalDateTime expiresAt,
            /** Whole days left, time-based or with an expiry; null otherwise. */
            Long daysLeft,
            Integer sessionsPurchased,
            Integer sessionsUsed,
            Integer sessionsLeft,
            Integer sessionsReserved,
            Integer sessionsAttended,
            Integer pointsFromVisits,
            java.util.List<PackageUsageEntry> history
    ) {}
}
