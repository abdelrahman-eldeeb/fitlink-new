package com.example.fitlink.membership.model;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-15a — a gym-defined membership plan, same shape as a TIME_BASED coach package. */
@Entity
@Table(name = "membership_tiers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MembershipTier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    /** Null = covers any of the gym's coaches. Set = a coach-specific tier that
     *  only funds sessions with that one coach, who is then fixed at booking. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coachProfile;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "duration_days", nullable = false)
    private Integer durationDays;

    @Column(length = 1000)
    private String description;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /** Whether this tier also covers the gym's classes, letting a member take a
     *  place without paying at the door. Off by default: a tier sold as
     *  sessions-only must not start covering classes because the field appeared. */
    @Column(name = "includes_classes", nullable = false)
    @Builder.Default
    private Boolean includesClasses = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
