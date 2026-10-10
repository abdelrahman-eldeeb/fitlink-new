package com.example.fitlink.fitness.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** One workout a health provider recorded (phase_cg), in FitLink's shape. */
@Entity
@Table(name = "health_workouts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HealthWorkout {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FitnessProviderType provider;

    @Column(name = "source_workout_id", nullable = false, length = 64)
    private String sourceWorkoutId;

    @Column(name = "sport_name", length = 60)
    private String sportName;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    private Double strain;

    @Column(name = "average_heart_rate")
    private Integer averageHeartRate;

    @Column(name = "max_heart_rate")
    private Integer maxHeartRate;

    private Double kilojoules;

    @Column(name = "distance_meters")
    private Double distanceMeters;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
