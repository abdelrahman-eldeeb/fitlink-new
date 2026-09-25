package com.example.fitlink.membership.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class MembershipDtos {
    private MembershipDtos() {}

    /** A membership is gym-wide — it is never bound to one coach.
     *  Nothing here was checked until 2026-09-16, and the gym click-through
     *  created a free tier from the screen (HANDOFF §0.0). A tier costs more
     *  than 1 EGP — the owner's rule, stricter than a package's "more than 0". */
    public record CreateMembershipTierRequest(
            @NotBlank(message = "Give the membership tier a name.")
            @Size(max = 150, message = "A tier name can be at most 150 characters.")
            String name,
            @NotNull(message = "Set a price for the membership tier.")
            @DecimalMin(value = "1.00", inclusive = false,
                    message = "A membership tier's price must be more than 1 EGP.")
            @Digits(integer = 8, fraction = 2,
                    message = "A price can have at most 8 digits before the decimal point and 2 after.")
            BigDecimal price,
            @NotNull(message = "Set how many days the membership lasts.")
            @Positive(message = "A membership has to last at least 1 day.")
            Integer durationDays,
            @Size(max = 1000, message = "A tier description can be at most 1000 characters.")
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

    public record PurchaseMembershipRequest(
            @NotNull(message = "A client profile is required.") Long clientProfileId,
            @NotNull(message = "Choose a membership.") Long membershipTierId,
            String promoCode,
            /** "VISA" | "TOKENS". Defaults to VISA when omitted; "CASH" is refused. */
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
            /** "VISA" | "TOKENS" ("CASH" on historical purchases), null on purchases predating the choice. */
            String paymentMethod,
            /** "CONFIRMED" for every new purchase; "PENDING" | "REJECTED" only on historical cash ones. */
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
            LocalDateTime purchasedAt,
            /** Whether the gym's link to this client's profile will open — not
             *  for a rejected cash sale or one refunded in full, unless the
             *  client is the gym's through something else. */
            Boolean clientProfileReachable
    ) {}
}
