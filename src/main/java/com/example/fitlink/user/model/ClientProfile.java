package com.example.fitlink.user.model;

import com.example.fitlink.gym.model.Gym;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Client-specific profile data (US-02). One-to-one with User where role = CLIENT.
 * No admin approval needed - clients are active immediately (US-01a).
 *
 * Why a separate table instead of just adding "gender" to User? Because
 * not every field belongs to every role - a coach doesn't need "gender" on
 * their profile, and a client doesn't need "bio". Splitting by role keeps
 * each table only holding fields that actually apply to it.
 */
@Entity
@Table(name = "client_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // @OneToOne + unique=true on the join column is what enforces "exactly
    // one ClientProfile per User" at the database level (see
    // uq_client_profiles_user in the schema).
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(length = 10)
    private String gender;

    /** Balance from resolved disputes where the client redeemed a refund to credit. */
    @Column(name = "credit_balance", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal creditBalance = BigDecimal.ZERO;

    /** US-22a/US-22b — money owed BY the client from late cancellations. Kept
     *  as a separate column from creditBalance (owed TO the client) to avoid
     *  sign-confusion bugs. Blocks new bookings/registrations while > 0. */
    @Column(name = "penalty_balance", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal penaltyBalance = BigDecimal.ZERO;

    /** "Trained previously with" - set when the client picks an existing coach. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "previous_coach_profile_id")
    private CoachProfile previousCoach;

    /** Free-text fallback when the previous trainer isn't on FitLink. */
    @Column(name = "previous_trainer_other")
    private String previousTrainerOther;

    /** "Trains in" - set when the client picks an existing gym. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trains_at_gym_id")
    private Gym trainsAtGym;

    /** Free-text fallback when the gym isn't on FitLink. */
    @Column(name = "trains_at_gym_other")
    private String trainsAtGymOther;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
