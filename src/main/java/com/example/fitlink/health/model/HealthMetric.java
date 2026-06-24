package com.example.fitlink.health.model;

import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A single timestamped health entry logged by a client (US-09a/b). Only
 * weightKg and heightCm are mandatory on the request - bmr is NEVER set by
 * the client; it's calculated server-side via the Mifflin-St Jeor equation
 * (see HealthMetricServiceImpl.computeBmr()), which also requires the
 * client's age (from User.dateOfBirth) and gender (from ClientProfile.gender)
 * - both must already be set on the profile before a metric can be logged.
 */
@Entity
@Table(name = "health_metrics")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HealthMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    // Mandatory - nullable=false because BMR cannot be computed without it.
    @Column(name = "weight_kg", nullable = false)
    private Double weightKg;

    @Column(name = "height_cm", nullable = false)
    private Double heightCm;

    /** Basal Metabolic Rate in kcal/day, Mifflin-St Jeor equation. Computed,
     *  not client-supplied - see HealthMetricServiceImpl.computeBmr(). */
    @Column(name = "bmr", nullable = false)
    private Integer bmr;

    @Column(name = "fitness_goal", length = 200)
    private String fitnessGoal;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_level", length = 30)
    private ActivityLevel activityLevel;

    @Column(name = "medical_info", length = 1000)
    private String medicalInfo;

    @CreationTimestamp
    @Column(name = "recorded_at", updatable = false)
    private LocalDateTime recordedAt;
}
