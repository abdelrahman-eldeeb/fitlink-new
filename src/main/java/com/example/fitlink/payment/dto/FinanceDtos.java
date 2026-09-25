package com.example.fitlink.payment.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Admin → Finance: the ledger (phase_br) and its totals. */
public final class FinanceDtos {

    private FinanceDtos() {}

    /** One movement of money, with every party and the source named. */
    public record TransactionRow(
            Long id,
            String reference,
            String type,
            String status,
            String sourceType,
            Long sourceId,
            String sourceLabel,
            BigDecimal amount,
            BigDecimal coachAmount,
            BigDecimal gymAmount,
            String currency,
            String reason,
            String paymentMethod,
            String settlementStatus,
            Long paymentId,
            String paymentReference,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            Long gymId,
            String gymName,
            Long initiatedByUserId,
            String initiatedByName,
            LocalDateTime createdAt,
            LocalDateTime completedAt
    ) {}

    public record TransactionPage(List<TransactionRow> items, int page, int size, boolean hasMore, long total) {}

    /**
     * The headline numbers. {@code heldInAdminCredit} is the platform
     * balance; {@code pendingPayouts} is what the Send money queue holds for
     * coaches and gyms right now (suspended shares included).
     */
    public record FinanceSummary(
            BigDecimal clientPayments,
            BigDecimal coachPayouts,
            BigDecimal gymPayouts,
            BigDecimal clientRefunds,
            BigDecimal heldInAdminCredit,
            BigDecimal pendingPayouts,
            long pendingPayoutCount,
            /** Card money taken for Tokens in the period (phase_bu). */
            BigDecimal tokenSales,
            /** Tokens clients hold right now, and what they are worth at the
             *  values they were bought at — what FitLink owes in Tokens. */
            long tokensOutstanding,
            BigDecimal tokenLiability
    ) {}

    /**
     * A package purchase, as admin sees it (brief §41). A package is payable
     * to its coach and gym as soon as it is paid: {@code coachPayoutStatus} /
     * {@code gymPayoutStatus} are PENDING (in admin credit, sendable now), SENT,
     * DIRECT (cash — handed to them, never through FitLink), AWAITING_PAYMENT
     * (cash not confirmed yet), REFUNDED, or NONE (no share).
     */
    public record PackagePurchaseRow(
            Long id, Long paymentId, String clientName, String packageName, String packageType,
            BigDecimal pricePaid, String paymentMethod, String paymentStatus, String activationStatus,
            LocalDateTime purchasedAt, LocalDateTime expiresAt,
            Integer sessionsPurchased, Integer sessionsUsed, Integer sessionsLeft, Integer sessionsReserved,
            String coachName, String gymName, BigDecimal gymSharePercentage,
            BigDecimal coachPayout, BigDecimal gymPayout, String coachPayoutStatus, String gymPayoutStatus,
            Integer visits, Integer pointsFromVisits) {}

    /** A membership purchase (brief §41). The fee is the gym's whole — no
     *  coach share is configured for memberships. */
    public record MembershipPurchaseRow(
            Long id, String clientName, String tierName, String gymName, String coachName,
            BigDecimal pricePaid, String paymentMethod, String paymentStatus, String activationStatus,
            LocalDateTime startsAt, LocalDateTime expiresAt,
            BigDecimal gymPayout, String gymPayoutStatus, long entries) {}

    /** One admin payout action (payout_events, phase_bt). */
    public record PayoutEventRow(
            Long id,
            /** HOLD, RELEASE_HOLD, SEND_TO_COACH, SEND_TO_GYM, SEND_TO_CLIENT */
            String action,
            /** A coach/gym send before the source's normal payout stage. */
            boolean overridePayout,
            String sourceType,
            Long sourceId,
            Long paymentId,
            Long clientMembershipId,
            String recipientType,
            Long clientProfileId,
            Long coachProfileId,
            Long gymId,
            BigDecimal amount,
            String previousState,
            String newState,
            String sourceStatus,
            String reason,
            /** Why a send FAILED (nothing moved). */
            String failureReason,
            Long adminUserId,
            String paymentReference,
            String payoutReference,
            String createdAt
    ) {}

    public record PayoutEventPage(List<PayoutEventRow> items, int page, int size, long total) {}
}
