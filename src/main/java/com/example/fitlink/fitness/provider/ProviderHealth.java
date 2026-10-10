package com.example.fitlink.fitness.provider;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Health data as FitLink models it, whoever measured it (phase_cg). A
 * {@link HealthFitnessProvider} translates its own API's JSON into these once;
 * nothing past the provider sees a WHOOP field name.
 *
 * <p>Every measure is nullable: an unscored day (WHOOP's {@code score_state}
 * other than {@code SCORED}) or a device that did not record it sends nothing,
 * and nothing is ever filled in to look complete.
 */
public final class ProviderHealth {
    private ProviderHealth() {}

    /** A physiological day. {@code end} is null while it is still going. */
    public record Cycle(String cycleId, LocalDateTime start, LocalDateTime end,
                        Double strain, Integer averageHeartRate, Integer maxHeartRate, Double kilojoules) {}

    /** The recovery scored for a day, after the sleep that ended it. */
    public record Recovery(String cycleId, String sleepId, Integer recoveryScore, Double hrvRmssdMs,
                           Integer restingHeartRate, Double spo2Percent, Double skinTempCelsius) {}

    /** One sleep; {@code nap} ones are not the night's sleep and are not shown. */
    public record Sleep(String sleepId, String cycleId, LocalDateTime start, LocalDateTime end, boolean nap,
                        /** Light + slow-wave + REM. */ Long sleepDurationMs, Long timeInBedMs,
                        Double performancePercent, Double efficiencyPercent, Double respiratoryRate) {}

    public record Workout(String workoutId, String sportName, LocalDateTime start, LocalDateTime end,
                          Double strain, Integer averageHeartRate, Integer maxHeartRate,
                          Double kilojoules, Double distanceMeters) {}

    /** Everything one sync read, each list in the provider's order. */
    public record Batch(List<Cycle> cycles, List<Recovery> recoveries, List<Sleep> sleeps,
                        List<Workout> workouts) {
        public static Batch empty() { return new Batch(List.of(), List.of(), List.of(), List.of()); }
    }
}
