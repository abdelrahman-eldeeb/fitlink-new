package com.example.fitlink.fitness.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * One physiological day of a client's health data, in FitLink's own shape
 * (phase_cg). For WHOOP a day is a cycle: its strain, the recovery scored for
 * it and the main sleep that ended it. Nothing here is WHOOP JSON — the
 * provider maps its responses into {@code ProviderHealth} records and
 * {@code HealthSyncService} stores them.
 *
 * <p>Written only by {@link com.example.fitlink.fitness.repository.HealthDayRepository#upsert}
 * and its siblings, keyed on (user, provider, cycle id). Deleted, with the
 * connection, on disconnect.
 */
@Entity
@Table(name = "health_days")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HealthDay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FitnessProviderType provider;

    @Column(name = "source_cycle_id", nullable = false, length = 64)
    private String sourceCycleId;

    @Column(name = "cycle_start", nullable = false)
    private LocalDateTime cycleStart;

    /** Null while the day is still going. */
    @Column(name = "cycle_end")
    private LocalDateTime cycleEnd;

    @Column(name = "day_strain")
    private Double dayStrain;

    @Column(name = "average_heart_rate")
    private Integer averageHeartRate;

    @Column(name = "max_heart_rate")
    private Integer maxHeartRate;

    private Double kilojoules;

    @Column(name = "recovery_score")
    private Integer recoveryScore;

    @Column(name = "hrv_rmssd_ms")
    private Double hrvRmssdMs;

    @Column(name = "resting_heart_rate")
    private Integer restingHeartRate;

    @Column(name = "spo2_percent")
    private Double spo2Percent;

    @Column(name = "skin_temp_celsius")
    private Double skinTempCelsius;

    @Column(name = "source_sleep_id", length = 64)
    private String sourceSleepId;

    @Column(name = "sleep_start")
    private LocalDateTime sleepStart;

    @Column(name = "sleep_end")
    private LocalDateTime sleepEnd;

    @Column(name = "sleep_duration_ms")
    private Long sleepDurationMs;

    @Column(name = "time_in_bed_ms")
    private Long timeInBedMs;

    @Column(name = "sleep_performance_percent")
    private Double sleepPerformancePercent;

    @Column(name = "sleep_efficiency_percent")
    private Double sleepEfficiencyPercent;

    @Column(name = "respiratory_rate")
    private Double respiratoryRate;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
