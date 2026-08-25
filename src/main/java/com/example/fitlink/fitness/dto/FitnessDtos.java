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
            /** ACTIVITY or WEARABLE — tells the app whether this feeds
             *  "My Runs" or "My Health". */
            String kind,
            boolean connected,
            /** True when a refresh was rejected: the user revoked access
             *  at the provider, or the refresh token expired. The app
             *  shows "reconnect" rather than failing silently later. */
            boolean needsReauth,
            /** False when this server has no credentials for the
             *  provider at all (Garmin, until its developer-program
             *  application is approved). */
            boolean available,
            LocalDateTime connectedAt,
            String scopes
    ) {}

    /** The URL to send the user to. Returned rather than redirected so
     *  the SPA controls the navigation. */
    public record ConnectStartResponse(String authorizationUrl) {}
}
