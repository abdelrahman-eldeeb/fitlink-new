package com.example.fitlink.payment.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A Paymob transaction for a booked session (US-06). The platform is funded
 * by coach/gym subscriptions, not per-transaction commission, so the client's
 * full amount is split only between coach and gym - never the platform.
 * Independent coaches keep 100% (coachPayoutAmount = amount, gymPayoutAmount
 * = null). Affiliated coaches split per their agreed gymRevenueSharePercentage.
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

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
