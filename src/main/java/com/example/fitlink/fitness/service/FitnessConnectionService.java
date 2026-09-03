package com.example.fitlink.fitness.service;

import com.example.fitlink.fitness.dto.FitnessDtos.ActivityResponse;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;

import java.time.LocalDate;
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
     * The user's recorded workouts since {@code since}, newest first — what
     * My Runs renders.
     *
     * <p><b>Fetched live, never stored.</b> There is no activities table and
     * deliberately so: Strava is the record of truth, an athlete can edit or
     * delete a run there at any time, and a local copy would start disagreeing
     * with the app the user actually recorded in — silently, and in the
     * direction that makes the app look wrong. Storing them would also mean
     * holding fitness data at rest for a feature that only ever displays it.
     * The cost is one provider round trip per view, which is why the endpoint
     * is rate-limited.
     *
     * <p>Throws {@code ConflictException} when the provider is not connected,
     * needs re-authorisation, or is not configured on this server — three
     * states the UI must tell apart from "no runs yet", and an empty list
     * cannot say any of them.
     */
    List<ActivityResponse> listActivities(Long userId, FitnessProviderType provider,
                                          LocalDate since);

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
