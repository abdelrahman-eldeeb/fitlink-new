package com.example.fitlink.fitness.provider;

import java.time.LocalDateTime;

/**
 * The normalised result of a token exchange or refresh, in the shape the
 * rest of the app wants — regardless of how the provider expressed it.
 *
 * Providers disagree on almost every detail here. Strava returns
 * `expires_at` as a unix timestamp; Fitbit returns `expires_in` seconds;
 * they name the user id `athlete.id` and `user_id` respectively. Each
 * provider class does that translation once, so nothing downstream has
 * to know whose tokens it is holding.
 *
 * `refreshToken` may come back null on a refresh: some providers only
 * reissue one when it rotates, and the caller must keep the existing one
 * rather than overwrite it with null — which would silently turn a live
 * connection into one that can never refresh again.
 */
public record ProviderTokens(
        String accessToken,
        String refreshToken,
        LocalDateTime expiresAt,
        String scopes,
        /** The user's id at the provider. Only present on the initial
         *  exchange; refreshes don't re-state it. */
        String providerUserId
) {}
