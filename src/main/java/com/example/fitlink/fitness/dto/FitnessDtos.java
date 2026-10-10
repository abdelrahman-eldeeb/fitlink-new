package com.example.fitlink.fitness.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * What the frontend is allowed to know about a connection and its runs.
 *
 * NOTE WHAT IS ABSENT: accessToken, refreshToken, and anything derived
 * from them. There is no field here for a provider credential, so no
 * change to a mapper can accidentally start returning one — which is
 * the integration requirement "no provider tokens ever sent to or
 * stored in the frontend", enforced by the type rather than by care.
 */
public final class FitnessDtos {
    private FitnessDtos() {}

    public record ConnectionResponse(
            String provider,
            boolean connected,
            /** True when a refresh was rejected: the user revoked access
             *  at the provider, or the refresh token expired. The app
             *  shows "reconnect" rather than failing silently later. */
            boolean needsReauth,
            /** False when this server has no provider for it at all
             *  (Strava disabled and no mock). Stored runs still show. */
            boolean available,
            LocalDateTime connectedAt,
            String scopes,
            /** When the last import finished, and how ("OK"/"FAILED"). */
            LocalDateTime lastSyncAt,
            String lastSyncStatus,
            /** True when this server runs the development stand-in for the
             *  provider. Never true in production (ProductionSafetyCheck). */
            boolean mock
    ) {}

    /** The URL to send the user to. Returned rather than redirected so
     *  the SPA controls the navigation. */
    public record ConnectStartResponse(String authorizationUrl) {}

    /** The outcome of "Sync now": runs written (new or updated) by this pass. */
    public record SyncResponse(int imported, LocalDateTime lastSyncAt) {}

    /** One row of the My Runs list. */
    public record RunSummary(
            Long id,
            String source,
            String name,
            String sportType,
            LocalDateTime startTime,
            Double distanceMeters,
            Integer movingTimeSeconds,
            /** Seconds per km over moving time; null without both. */
            Double paceSecondsPerKm
    ) {}

    public record RunPage(List<RunSummary> items, int page, int size, boolean hasMore, long total) {}

    /** One run in full, read from FitLink's own copy. */
    public record RunDetail(
            Long id,
            String source,
            String name,
            String sportType,
            LocalDateTime startTime,
            Double distanceMeters,
            Integer movingTimeSeconds,
            Integer elapsedTimeSeconds,
            Double paceSecondsPerKm,
            Double averageSpeedMps,
            Double maxSpeedMps,
            Double totalElevationGainMeters,
            Double averageHeartrate,
            Double maxHeartrate,
            Double calories,
            Double startLatitude,
            Double startLongitude,
            Double endLatitude,
            Double endLongitude,
            /** Google encoded polyline, decoded by the map on the client. */
            String routePolyline,
            String description,
            LocalDateTime importedAt,
            LocalDateTime updatedAt
    ) {}

    /** Totals over a range ("week", "month", "30d", "all"). */
    public record RunStats(
            String range,
            /** First instant counted; null for all time. */
            LocalDateTime from,
            long runs,
            double distanceMeters,
            long movingTimeSeconds,
            /** Over runs that have both a distance and a time; null if none. */
            Double averagePaceSecondsPerKm,
            Double averageSpeedMps,
            double longestRunMeters,
            double elevationGainMeters
    ) {}

    /** One week (starting Monday) or one month. Empty periods are included. */
    public record RunPeriod(LocalDate start, long runs, double distanceMeters, long movingTimeSeconds) {}
}
