package com.example.fitlink.fitness.dto;

import java.time.LocalDateTime;

/**
 * What the frontend is allowed to know about a connection.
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
            /** False when this server has no credentials for the
             *  provider at all. */
            boolean available,
            LocalDateTime connectedAt,
            String scopes
    ) {}

    /** The URL to send the user to. Returned rather than redirected so
     *  the SPA controls the navigation. */
    public record ConnectStartResponse(String authorizationUrl) {}

    /**
     * One recorded workout, as My Runs shows it.
     *
     * <p>A straight projection of {@code ActivityFitnessProvider.ProviderActivity}
     * rather than that record reused: the provider record is an internal
     * normalisation shape and may grow fields (cadence, power, a polyline) that
     * are not the frontend's business, and a DTO the controller owns is what
     * stops that leaking by default.
     *
     * <p>Nothing here is stored. These come from the provider on each request —
     * see {@code FitnessConnectionService.listActivities} for why.
     *
     * <p>{@code type} is the provider's own string ("Run", "Ride", "Walk"). It
     * is not an enum on purpose: providers add types regularly, and an unknown
     * one should appear in the list rather than break deserialisation. The
     * frontend translates the ones it knows and shows the raw string otherwise.
     */
    public record ActivityResponse(
            String providerActivityId,
            String name,
            String type,
            LocalDateTime startedAt,
            Integer movingTimeSeconds,
            Double distanceMeters,
            Double elevationGainMeters,
            Double averageHeartRate
    ) {}
}
