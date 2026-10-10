package com.example.fitlink.fitness.provider;

import java.time.LocalDateTime;

/**
 * A provider that measures the client's body — recovery, sleep, strain,
 * workouts — and feeds My Health (phase_cg). WHOOP today; the counterpart of
 * {@link ActivityFitnessProvider}, which feeds My Runs.
 *
 * <p>Two implementations for WHOOP, at most one a bean at a time:
 * {@link RealWhoopProvider} ({@code fitlink.fitness.whoop.enabled=true}, the
 * only class that calls api.prod.whoop.com) and {@link MockWhoopProvider}
 * (development and tests only; production refuses to start with it). With
 * neither, "Connect WHOOP" says it is not available yet and nothing else
 * changes.
 *
 * <p>Nothing renders from a provider: {@code HealthSyncService} stores what it
 * returns, and every screen reads FitLink's stored copy. So a coach opening a
 * client never causes a WHOOP call, and WHOOP being down breaks no page.
 */
public interface HealthFitnessProvider extends FitnessProvider {

    /**
     * Everything that started or changed on or after {@code since}, all pages.
     *
     * @param accessToken decrypted and known-fresh (FitnessConnectionService
     *        refreshes before the call).
     * @throws ProviderCallException when the provider refused or could not be
     *         reached — never a partial or empty batch in place of a failure,
     *         so a failed sync is never recorded as a successful one.
     */
    ProviderHealth.Batch fetchHealth(String accessToken, LocalDateTime since);

    /**
     * Whether a webhook delivery really came from the provider: its signature
     * over the timestamp and the raw body, with the app's secret.
     */
    boolean verifyWebhookSignature(String timestamp, byte[] rawBody, String signature);
}
