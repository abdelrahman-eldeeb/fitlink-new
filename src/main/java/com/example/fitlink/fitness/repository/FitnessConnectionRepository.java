package com.example.fitlink.fitness.repository;

import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface FitnessConnectionRepository extends JpaRepository<FitnessConnection, Long> {

    /** The lookup on every outbound provider call, and the one that makes
     *  a second connect() for the same provider an update, not a duplicate. */
    Optional<FitnessConnection> findByUserIdAndProvider(Long userId, FitnessProviderType provider);

    /** Drives the connections screen — which of the four are linked. */
    List<FitnessConnection> findByUserId(Long userId);

    /** Resolves an inbound webhook (Strava athlete id, Fitbit user id)
     *  back to the connection it belongs to. */
    Optional<FitnessConnection> findByProviderAndProviderUserId(FitnessProviderType provider,
                                                                String providerUserId);

    /**
     * Connections whose token is at or past the given cutoff and that
     * aren't already known-dead. Excluding needs_reauth rows matters:
     * retrying a grant the user has revoked just burns rate limit
     * against the provider forever.
     */
    List<FitnessConnection> findByTokenExpiresAtBeforeAndNeedsReauthFalse(LocalDateTime cutoff);

    void deleteByUserIdAndProvider(Long userId, FitnessProviderType provider);

    /** The scheduled health sync's work list: live connections of one provider. */
    List<FitnessConnection> findByProviderAndNeedsReauthFalse(FitnessProviderType provider);
}
