package com.example.fitlink.fitness.provider;

import java.time.LocalDate;
import java.util.List;

/**
 * A provider that yields discrete recorded workouts — Strava today.
 * Feeds the client's "My Runs" section.
 */
public interface ActivityFitnessProvider extends FitnessProvider {

    /**
     * @param accessToken already decrypted and known-fresh — the caller
     *        (FitnessConnectionService) refreshes before calling, so no
     *        provider has to reimplement expiry handling.
     */
    List<ProviderActivity> fetchActivities(String accessToken, LocalDate since);

    /**
     * One workout, normalised. Providers name these wildly differently
     * (`moving_time` vs `duration` vs `activeDuration`); the translation
     * happens once per provider so "My Runs" sees one shape.
     */
    record ProviderActivity(
            String providerActivityId,
            String name,
            /** RUN, RIDE, WALK, … as the provider reported it. Kept as a
             *  string rather than an enum: providers invent new types
             *  regularly, and an unknown one should show up in the list
             *  rather than fail to deserialise. */
            String type,
            java.time.LocalDateTime startedAt,
            Integer movingTimeSeconds,
            Double distanceMeters,
            Double elevationGainMeters,
            Double averageHeartRate
    ) {}
}
