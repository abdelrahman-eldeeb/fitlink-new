package com.example.fitlink.fitness.provider;

import java.time.LocalDate;
import java.util.List;

/**
 * A provider that yields continuous body telemetry from a worn device —
 * Fitbit and Garmin today, Whoop later. Feeds the client's "My Health"
 * section, alongside the HealthMetric entries they log themselves.
 *
 * Kept apart from {@link ActivityFitnessProvider} because the data is a
 * different shape and lands on a different screen; see FitnessProvider
 * for why the spec's single fetchActivities() was split.
 */
public interface WearableFitnessProvider extends FitnessProvider {

    /**
     * @param accessToken already decrypted and known-fresh — see
     *        ActivityFitnessProvider.fetchActivities.
     */
    List<DailyHealthSnapshot> fetchDailyHealth(String accessToken, LocalDate since);

    /**
     * One day of readings. Every field is nullable on purpose: which
     * ones a user actually has depends on their device and on the scopes
     * they granted — a tracker without a heart-rate sensor simply has no
     * resting heart rate, and that is not an error state.
     *
     * Deliberately NOT written into HealthMetric: that entity requires
     * weight and height and computes BMR from them, so steps and sleep
     * do not belong in it. These sit beside it on the same screen.
     */
    record DailyHealthSnapshot(
            LocalDate date,
            Integer steps,
            Double distanceMeters,
            Integer activeMinutes,
            Integer restingHeartRate,
            Integer sleepMinutes,
            Integer caloriesOut
    ) {}
}
