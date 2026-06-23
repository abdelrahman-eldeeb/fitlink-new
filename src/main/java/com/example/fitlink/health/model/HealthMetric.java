package com.example.fitlink.health.model;

import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A single timestamped health entry logged by a client (US-09a). Only
 * weightKg and heightCm are mandatory - everything else is optional context.
 * bmi is NEVER set by the client; it's calculated server-side from
 * weight/height every time a metric is logged (see HealthMetricServiceImpl)
 * so it can never drift out of sync with the values it's derived from.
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

    // Mandatory - nullable=false because BMI cannot be computed without it.
    @Column(name = "weight_kg", nullable = false)
    private Double weightKg;

    @Column(name = "height_cm", nullable = false)
    private Double heightCm;

    // Computed, not client-supplied - see HealthMetricServiceImpl.computeBmi().
    @Column(name = "bmi", nullable = false)
    private Double bmi;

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
