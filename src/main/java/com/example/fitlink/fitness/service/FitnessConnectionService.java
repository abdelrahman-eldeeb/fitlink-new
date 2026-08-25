package com.example.fitlink.fitness.service;

import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;

import java.util.List;

public interface FitnessConnectionService {

    /** Issues a single-use state and returns the provider's consent URL. */
    String startConnect(Long userId, FitnessProviderType provider);

    /**
     * Validates the callback's state, exchanges the code, and stores the
     * encrypted tokens.
     *
     * @return the user the connection now belongs to — taken from the
     *         state, never from the request.
     */
    Long completeConnect(FitnessProviderType provider, String code, String state);

    /** Every provider and its status, including ones never connected,
     *  so the app can render the whole list from one call. */
    List<ConnectionResponse> listConnections(Long userId);

    void disconnect(Long userId, FitnessProviderType provider);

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
}
