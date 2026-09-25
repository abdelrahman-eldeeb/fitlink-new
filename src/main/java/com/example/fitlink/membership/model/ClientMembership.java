package com.example.fitlink.membership.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.model.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-15a — a client's purchased membership. No completion hook: pure "access for N
 *  days," nothing to consume (unlike a SESSION_COUNT package). */
@Entity
@Table(name = "client_memberships")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "membership_tier_id", nullable = false)
    private MembershipTier membershipTier;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "price_paid", nullable = false, precision = 10, scale = 2)
    private BigDecimal pricePaid;

    /**
     * Whether the gym can spend this fee yet.
     *
     * <p>A membership writes no {@code payments} row — the gym keeps all of it,
     * so there is no split to record — which is why it carries its own copy of
     * the flag rather than borrowing one. A card fee sits in the platform's
     * holding account until the first entry scan; cash is not collected at all
     * until a scan confirms it, so it is born RELEASED.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "settlement_status", nullable = false, length = 12)
    @Builder.Default
    private com.example.fitlink.payment.model.SettlementStatus settlementStatus =
            com.example.fitlink.payment.model.SettlementStatus.RELEASED;

    @Column(name = "released_at")
    private LocalDateTime releasedAt;

    /** Admin put the gym's fee ON HOLD (phase_bt): Send refuses it until the
     *  hold is released. Never touches the membership's access. */
    @Column(name = "payout_held_at")
    private LocalDateTime payoutHeldAt;

    @Column(name = "payout_held_by")
    private Long payoutHeldBy;

    @Column(name = "payout_hold_reason", length = 500)
    private String payoutHoldReason;

    /** What admin sent back to the client out of the still-held fee ("Send to
     *  client", phase_bt). The gym is sent only what is left. */
    @Column(name = "admin_refunded_amount", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal adminRefundedAmount = BigDecimal.ZERO;

    @CreationTimestamp
    @Column(name = "purchased_at", updatable = false)
    private LocalDateTime purchasedAt;

    /** How this purchase was paid for — CASH is settled with the gym. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 10)
    private PaymentMethod paymentMethod;

    /** A CASH membership is unusable until the gym confirms the money arrived;
     *  VISA is CONFIRMED on creation. */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_confirmation_status", nullable = false, length = 10)
    @Builder.Default
    private PaymentConfirmationStatus paymentConfirmationStatus = PaymentConfirmationStatus.CONFIRMED;
}
