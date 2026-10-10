package com.example.fitlink.fitness.provider;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A provider that yields discrete recorded workouts — Strava today.
 * Feeds the client's "My Runs" through {@code StravaSyncService}, which stores
 * what it returns; nothing reads a provider to render a screen.
 */
public interface ActivityFitnessProvider extends FitnessProvider {

    /**
     * Every activity started on or after {@code since}, all pages.
     *
     * @param accessToken already decrypted and known-fresh — the caller
     *        (FitnessConnectionService) refreshes before calling, so no
     *        provider has to reimplement expiry handling.
     * @throws ProviderCallException when the provider refused or could not be
     *         reached. Never an empty list in place of a failure: a sync that
     *         read nothing must not record itself as successful.
     */
    List<ProviderActivity> fetchActivities(String accessToken, LocalDate since);

    /**
     * One workout, normalised. Providers name these wildly differently
     * (`moving_time` vs `duration` vs `activeDuration`); the translation
     * happens once per provider so the sync sees one shape. Every measure is
     * nullable: a device that did not record it sends nothing.
     */
    record ProviderActivity(
            String providerActivityId,
            String name,
            /** The provider's own type string ("Run", "TrailRun", "Ride"…).
             *  Which ones count as runs is {@code RunActivityTypes}' call. */
            String type,
            LocalDateTime startedAt,
            Integer movingTimeSeconds,
            Integer elapsedTimeSeconds,
            Double distanceMeters,
            Double elevationGainMeters,
            Double averageSpeedMps,
            Double maxSpeedMps,
            Double averageHeartRate,
            Double maxHeartRate,
            /** Only on a single-activity read at Strava; null from the list. */
            Double calories,
            Double startLatitude,
            Double startLongitude,
            Double endLatitude,
            Double endLongitude,
            /** Google encoded polyline of the route, if any. */
            String routePolyline,
            /** Only on a single-activity read at Strava; null from the list. */
            String description,
            /** The provider's id of the athlete who owns it. The sync stores
             *  an activity only for its own athlete. */
            String ownerAthleteId
    ) {}
}
