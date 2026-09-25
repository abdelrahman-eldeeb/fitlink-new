package com.example.fitlink.payment.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One movement of money, written in the same transaction as the balance it
 * moves (phase_br). Answers "why did this person receive this money?": each row
 * names its source (booking, class place, package or membership, and the
 * original payment), the parties, the admin who pressed the button, and a
 * reference of its own.
 *
 * <p>Ids rather than associations: a ledger row is read back as a flat record
 * and must never lazily drag a booking graph into an admin list.
 *
 * <p>Status reuses {@link PaymentStatus}: a row is written COMPLETED when the
 * money moved. What is still owed is not a row — it is the payment's held split
 * (see QrPayoutService), so the obligation and the movement cannot disagree.
 */
@Entity
@Table(name = "financial_transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FinancialTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FinancialTransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PaymentStatus status = PaymentStatus.COMPLETED;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 12)
    private FinancialSourceType sourceType;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** The coach's part of {@code amount}: the split of a payment, or what a
     *  refund took back off (or out of escrow for) the coach's share. */
    @Column(name = "coach_amount", precision = 10, scale = 2)
    private BigDecimal coachAmount;

    @Column(name = "gym_amount", precision = 10, scale = 2)
    private BigDecimal gymAmount;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "EGP";

    /** Machine-readable why: ADMIN_SEND, ADMIN_REFUND, CLIENT_CANCELLATION, … */
    @Column(nullable = false, length = 40)
    private String reason;

    @Column(name = "payment_method", length = 10)
    private String paymentMethod;

    /** Where a CLIENT_PAYMENT's money went: HELD in admin credit, or RELEASED
     *  straight to the earner (cash). */
    @Enumerated(EnumType.STRING)
    @Column(name = "settlement_status", length = 12)
    private SettlementStatus settlementStatus;

    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "class_registration_id")
    private Long classRegistrationId;

    @Column(name = "client_package_id")
    private Long clientPackageId;

    @Column(name = "client_membership_id")
    private Long clientMembershipId;

    /** A Token purchase (phase_bu) — the source of a TOKEN_PURCHASE row. */
    @Column(name = "token_purchase_id")
    private Long tokenPurchaseId;

    @Column(name = "client_profile_id")
    private Long clientProfileId;

    @Column(name = "coach_profile_id")
    private Long coachProfileId;

    @Column(name = "gym_id")
    private Long gymId;

    /** The admin who sent or refunded it; null for a client's own payment or
     *  a system action (a sweep, a cascade). */
    @Column(name = "initiated_by_user_id")
    private Long initiatedByUserId;

    /** This movement's own reference: PAY-…, PO-…, RF-…. */
    @Column(nullable = false, length = 40, unique = true)
    private String reference;

    /** The payment provider's transaction id, when there is one. */
    @Column(name = "payment_reference", length = 100)
    private String paymentReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
