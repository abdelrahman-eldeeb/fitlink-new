package com.example.fitlink.gym.model;

import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A coach's application to a gym's open position (US-03b: coach applies,
 * US-03c: gym reviews). On ACCEPTED, CoachProfile.affiliatedGym is set.
 */
@Entity
@Table(name = "coach_applications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoachApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gym_position_id", nullable = false)
    private GymPosition gymPosition;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ApplicationStatus status = ApplicationStatus.PENDING;

    /** WITHDRAWN by its gym's suspension (phase_bm): reinstating the gym makes
     *  it PENDING again where that still makes sense, and clears this. */
    @Column(name = "withdrawn_by_suspension", nullable = false)
    @Builder.Default
    private Boolean withdrawnBySuspension = false;

    @CreationTimestamp
    @Column(name = "applied_at", updatable = false)
    private LocalDateTime appliedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
