package com.example.fitlink.penalty.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-22a — a late-cancellation penalty charge. Exactly one of
 *  booking/classRegistration is set (mirrors Dispute's shape). coach/gym
 *  are denormalized onto the row as a simple attribution record, not a
 *  full payout ledger.
 *
 *  US-58a/US-62b — payerType says who the amount is actually debited from.
 *  client is nullable because a gym class-level penalty (US-62b) can affect
 *  many registrations at once, so there's no single counterparty client. */
@Entity
@Table(name = "penalty_charges")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PenaltyCharge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id")
    private ClientProfile client;

    @Enumerated(EnumType.STRING)
    @Column(name = "payer_type", nullable = false, length = 10)
    @Builder.Default
    private PenaltyPayerType payerType = PenaltyPayerType.CLIENT;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_registration_id")
    private ClassRegistration classRegistration;

    /** US-62b — set instead of classRegistration for a class-level (not
     *  one-client) gym penalty, where deactivation affected many registrations
     *  at once and there's no single counterparty registration to point at. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_schedule_id")
    private ClassSchedule classSchedule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id")
    private Gym gym;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** US-65 — cumulative amount credited back to the payer via approved
     *  appeals. Net amount still owed is amount - reversedAmount. */
    @Column(name = "reversed_amount", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal reversedAmount = BigDecimal.ZERO;

    @Column(nullable = false)
    @Builder.Default
    private Boolean paid = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;
}
