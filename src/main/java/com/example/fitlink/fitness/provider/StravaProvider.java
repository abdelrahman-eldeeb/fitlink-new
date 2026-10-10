package com.example.fitlink.fitness.provider;

import java.util.Optional;

/**
 * Strava, as the rest of FitLink sees it. Two implementations, exactly one of
 * which is a bean at a time:
 * <ul>
 *   <li>{@link RealStravaProvider} — {@code fitlink.fitness.strava.enabled=true};
 *       the only class that speaks HTTP to strava.com.</li>
 *   <li>{@link MockStravaProvider} — {@code enabled=false} and
 *       {@code mock-enabled=true}; in-memory athletes and runs for development
 *       and tests. Production refuses to start with it on
 *       ({@code ProductionSafetyCheck}).</li>
 * </ul>
 * With neither, there is no Strava bean: connecting is "not available on this
 * server", and every stored run is still shown.
 *
 * <p>OAuth (authorise, exchange, refresh) and the activity list are inherited;
 * this adds what the sync and webhooks need on top.
 */
public interface StravaProvider extends ActivityFitnessProvider {

    /**
     * One activity in full (calories and description are only here).
     *
     * @return empty when Strava answers 404 — the activity was deleted or made
     *         unreadable to us, which is how a delete event is confirmed.
     * @throws ProviderCallException for any other failure.
     */
    Optional<ProviderActivity> fetchActivity(String accessToken, String activityId);

    /**
     * Withdraws FitLink's access at Strava when the user disconnects.
     * Best-effort: a failure here must not stop FitLink forgetting the tokens.
     */
    void revoke(String accessToken);
}
