package com.example.fitlink.user.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.specialty.model.Specialty;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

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

    /** phase_cc — key of the FitLink avatar the client picked (artwork ships
     *  with the frontend). Null until they pick one. */
    @Column(name = "avatar_key", length = 32)
    private String avatarKey;

    /** US-26a — client's location, used to rank coach recommendations by
     *  proximity (coach.city match) alongside fitness-goal overlap. */
    @Column(length = 100)
    private String city;

    /** Single signed ledger: positive = credit owed TO the client (resolved dispute
     *  refunds), negative = a late-cancellation penalty (US-22a) owed BY the client.
     *  Blocks new bookings/registrations while negative (US-22b). */
    @Column(name = "credit_balance", nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal creditBalance = BigDecimal.ZERO;

    /** Client-side toggle — when true, coaches can no longer send this
     *  client a CoachInquiry, and a coach who has not worked with them cannot
     *  read their profile, health notes or progress (OwnershipGuard.
     *  mayBrowseProspect). True for a new client: being open is the client's
     *  choice, not a side effect of signing up (owner, 2026-09-18; phase_au). */
    @Column(name = "block_coach_inquiries", nullable = false)
    @Builder.Default
    private Boolean blockCoachInquiries = true;

    /** US-25a — fitness goals picked from the same specialty list coaches
     *  are tagged with, so recommendations can match on shared specialty. */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "client_fitness_goals",
            joinColumns = @JoinColumn(name = "client_profile_id"),
            inverseJoinColumns = @JoinColumn(name = "specialty_id")
    )
    private Set<Specialty> fitnessGoals;

    // Training background moved to client_previous_trainers / client_training_gyms
    // in phase O — a client can name several of each. The four singular columns
    // that used to live here (previous_coach_profile_id, previous_trainer_other,
    // trains_at_gym_id, trains_at_gym_other) have been dropped.

    /** US-47a — this client's own shareable code; every client gets one at
     *  registration, whether or not they were themselves referred. */
    @Column(name = "referral_code", unique = true, length = 20)
    private String referralCode;

    /** US-47a/US-48/US-49a — single unified balance: credited by referrals
     *  and completed sessions, debited by perk redemptions. */
    @Column(name = "loyalty_points", nullable = false)
    @Builder.Default
    private Integer loyaltyPoints = 0;

    /** One per booking an admin marked NO_SHOW — the client counterpart of
     *  CoachProfile.cancellationStrikes (owner decision 2026-09-23). Taken back
     *  if the admin corrects that booking out of NO_SHOW. */
    @Column(name = "no_show_strikes", nullable = false)
    @Builder.Default
    private Integer noShowStrikes = 0;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
