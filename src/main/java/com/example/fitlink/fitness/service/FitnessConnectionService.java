package com.example.fitlink.fitness.service;

import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;

import java.util.List;

public interface FitnessConnectionService {

    /** Issues a single-use state and returns the provider's consent URL. */
    String startConnect(Long userId, FitnessProviderType provider);

    /**
     * Validates the state, exchanges the code, and stores the encrypted
     * tokens. The state must have been issued to {@code sessionUserId}: a
     * consent link started by someone else is refused. Refuses a provider
     * account already linked to a different FitLink account.
     */
    void completeConnect(FitnessProviderType provider, String code, String state, Long sessionUserId);

    /** Every provider and its status, including ones never connected,
     *  so the app can render the whole list from one call. */
    List<ConnectionResponse> listConnections(Long userId);

    /**
     * Withdraws access at the provider (best-effort) and deletes the stored
     * tokens. The user's runs stay unless
     * {@code fitlink.fitness.runs.keep-after-disconnect} is false.
     */
    void disconnect(Long userId, FitnessProviderType provider);

    /**
     * The provider told us (webhook) that the user withdrew FitLink's access
     * on its side. Same end state as {@link #disconnect}, minus the call back
     * to the provider.
     */
    void revokedAtProvider(Long userId, FitnessProviderType provider);

    /**
     * Returns a decrypted, known-fresh access token, refreshing first if
     * the stored one is expired or close to it.
     *
     * Every outbound provider call goes through here — that is what
     * keeps expiry handling out of the individual providers, and what
     * guarantees a refresh failure is recorded as needsReauth rather
     * than surfacing as an unexplained 401 inside some unrelated
     * request.
     */
    String freshAccessToken(FitnessConnection connection);

    /** A data call was refused with a token we believed good: the grant is
     *  gone. Recorded so the app says "reconnect". */
    void markNeedsReauth(Long connectionId);
}
