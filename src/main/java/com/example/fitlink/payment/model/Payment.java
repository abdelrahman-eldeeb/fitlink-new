package com.example.fitlink.payment.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A Paymob transaction for a booked session (US-06). With the platform now
 * funded by coach/gym subscriptions rather than per-transaction commission,
 * the full amount is simply the price the client was charged - no split.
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
    @JoinColumn(name = "booking_id", nullable = false, unique = true)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** Null if the coach was independent for this booking; otherwise the gym's cut. */
    @Column(name = "gym_payout_amount", precision = 10, scale = 2)
    private BigDecimal gymPayoutAmount;

    @Column(name = "paymob_transaction_id", length = 100)
    private String paymobTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
