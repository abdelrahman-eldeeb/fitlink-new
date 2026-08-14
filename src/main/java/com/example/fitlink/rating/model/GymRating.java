package com.example.fitlink.rating.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One star rating + optional review of a gym, from one of two sources: an
 * attended class (US-13b) or a membership that has run out.
 *
 * Exactly one of the two is set, enforced by ck_gym_ratings_one_source — so
 * always null-check before reading either. Both feed the gym's average, which
 * is why they share a table rather than living in two.
 */
@Entity
@Table(name = "gym_ratings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GymRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_registration_id", unique = true)
    private ClassRegistration classRegistration;

    /** Set instead of classRegistration when the rating is of a membership. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_membership_id", unique = true)
    private ClientMembership clientMembership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Column(nullable = false)
    private Short stars;

    @Column(name = "review_text", length = 1000)
    private String reviewText;

    /** US-34 — VISIBLE by default; flagged reviews start PENDING until an admin approves them. */
    @Enumerated(EnumType.STRING)
    @Column(name = "moderation_status", nullable = false, length = 10)
    @Builder.Default
    private ModerationStatus moderationStatus = ModerationStatus.VISIBLE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
