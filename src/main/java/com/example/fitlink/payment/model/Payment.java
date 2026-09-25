package com.example.fitlink.payment.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A Paymob transaction for a booked session or a package purchase (US-06).
 * The platform is funded by coach/gym subscriptions, not per-transaction
 * commission, so the client's full amount is split only between coach and gym
 * - never the platform. Independent coaches keep 100% (coachPayoutAmount =
 * amount, gymPayoutAmount = null). Affiliated coaches split per their agreed
 * gymRevenueSharePercentage, and the same percentage applies whether the money
 * arrived one session at a time or as a package bought up front.
 */
@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", unique = true)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id")
    private ClientProfile client;

    /** Set for a PACKAGE payment instead of a booking — the purchase whose
     *  price this row splits. Who receives each side of the split is read off
     *  the package's coach, exactly as a booking payment reads it off the
     *  booking's coach. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id", unique = true)
    private com.example.fitlink.pkg.model.ClientPackage clientPackage;

    /** Set for a CLASS payment — the place whose price this row splits. The
     *  gym and the coach who receives a share are both read off the class
     *  schedule behind it. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_registration_id", unique = true)
    private com.example.fitlink.schedule.model.ClassRegistration classRegistration;

    /** The full price the client pays - always 100% of the booking price,
     *  regardless of how it's subsequently split between coach and gym. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** Null if the coach was independent for this booking; otherwise the gym's cut. */
    @Column(name = "gym_payout_amount", precision = 10, scale = 2)
    private BigDecimal gymPayoutAmount;

    /** Always set - equals amount when independent (coach keeps everything),
     *  or amount minus gymPayoutAmount when affiliated. Explicit rather than
     *  left for the client app to compute from the other two fields. */
    @Column(name = "coach_payout_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal coachPayoutAmount;

    @Column(name = "paymob_transaction_id", length = 100)
    private String paymobTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    /** Who paid. A booking is always a client; a penalty settlement can be any
     *  of the three. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payer_type", nullable = false, length = 10)
    @Builder.Default
    private PaymentPayerType payerType = PaymentPayerType.CLIENT;

    /** What the money was for — see the shape constraint in phase_s. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PaymentPurpose purpose = PaymentPurpose.BOOKING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private com.example.fitlink.user.model.CoachProfile coach;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id")
    private com.example.fitlink.gym.model.Gym gym;

    /**
     * Whether the earner can actually spend this yet.
     *
     * <p>HELD means the client's card was charged and the split was worked out,
     * but the money is in the platform's holding account waiting on the QR scan
     * that says the service was delivered. RELEASED means it is in the coach's
     * and gym's balances.
     *
     * <p>Cash is born RELEASED, because a cash payment is only ever recorded at
     * the moment somebody confirms the notes are in their hand — there is
     * nothing to hold. Defaulting to RELEASED also means every payment written
     * before this column existed keeps meaning what it meant.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "settlement_status", nullable = false, length = 12)
    @Builder.Default
    private SettlementStatus settlementStatus = SettlementStatus.RELEASED;

    @Column(name = "released_at")
    private LocalDateTime releasedAt;

    /**
     * When the coach's / the gym's share left admin credit <b>on its own</b>,
     * while the other side's waited (phase_ba, owner decision 2026-09-19: a
     * suspended party's share stays held, the other party's is sendable). The
     * payment stays HELD until every share with money in it has gone. Null on a
     * payment sent whole — releasedAt covers both sides then.
     */
    @Column(name = "coach_released_at")
    private LocalDateTime coachReleasedAt;

    @Column(name = "gym_released_at")
    private LocalDateTime gymReleasedAt;

    /**
     * Admin put the coach's / the gym's share ON HOLD (phase_bt): it is still
     * eligible, but Send refuses it until admin releases the hold. Held and
     * released shares are logged in payout_events; these columns are only the
     * current hold. A hold never changes the booking, class or package.
     */
    @Column(name = "coach_payout_held_at")
    private LocalDateTime coachPayoutHeldAt;

    @Column(name = "coach_payout_held_by")
    private Long coachPayoutHeldBy;

    @Column(name = "coach_payout_hold_reason", length = 500)
    private String coachPayoutHoldReason;

    @Column(name = "gym_payout_held_at")
    private LocalDateTime gymPayoutHeldAt;

    @Column(name = "gym_payout_held_by")
    private Long gymPayoutHeldBy;

    @Column(name = "gym_payout_hold_reason", length = 500)
    private String gymPayoutHoldReason;

    /** The coach's share has reached the coach's credit. */
    public boolean coachShareCredited() {
        return settlementStatus != SettlementStatus.HELD || coachReleasedAt != null;
    }

    /** The gym's share has reached the gym's credit. */
    public boolean gymShareCredited() {
        return settlementStatus != SettlementStatus.HELD || gymReleasedAt != null;
    }

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
