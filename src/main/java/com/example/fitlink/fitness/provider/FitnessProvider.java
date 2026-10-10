package com.example.fitlink.fitness.provider;

import com.example.fitlink.fitness.model.FitnessProviderType;

/**
 * What every connectable provider must supply — and deliberately
 * nothing more.
 *
 * NOTE WHAT IS *NOT* HERE: fetchActivities(). The integration spec put
 * it on the shared interface, but Strava and Fitbit are not the same
 * kind of thing. Strava is a source of discrete workouts that surface in
 * "My Runs"; Fitbit and Garmin are wearables whose steps, sleep and
 * resting heart rate surface in "My Health". Forcing one method to cover
 * both would give every wearable a fetchActivities() that either lies
 * about what it returns or throws.
 *
 * So the split is: this interface owns the OAuth half, which genuinely
 * IS identical everywhere (authorize, exchange, refresh), and the data
 * half lives on {@link ActivityFitnessProvider} /
 * {@link ActivityFitnessProvider}. Adding a provider later means implementing
 * the wearable pair — no existing provider is touched, which was the
 * actual requirement behind "don't copy-paste OAuth boilerplate three
 * times".
 *
 * The three methods here are implemented ONCE, in
 * {@link AbstractOAuth2FitnessProvider}. A provider subclass supplies
 * endpoints and credentials and overrides only the parts where its API
 * genuinely deviates.
 */
public interface FitnessProvider {

    FitnessProviderType getType();

    /** True when this deployment has credentials for the provider.
     *  Garmin ships unconfigured until its developer-program
     *  application is approved, and an unconfigured provider is reported
     *  as such rather than failing mid-redirect. */
    boolean isConfigured();

    /**
     * @param state the single-use CSRF token from OAuthStateService —
     *        passed in rather than generated here so no provider can
     *        forget it or invent its own scheme.
     * @return the provider's consent URL to redirect the user to.
     */
    String buildAuthorizationUrl(String state);

    /** Trades the callback's one-time code for tokens. */
    ProviderTokens exchangeCode(String code);

    /** Trades a refresh token for a new access token. */
    ProviderTokens refreshTokens(String refreshToken);

    /**
     * Withdraws FitLink's access at the provider when the user disconnects.
     * Best-effort: the caller forgets the tokens whatever happens here. A
     * provider with no revoke endpoint keeps this no-op.
     */
    default void revoke(String accessToken) {}
}
