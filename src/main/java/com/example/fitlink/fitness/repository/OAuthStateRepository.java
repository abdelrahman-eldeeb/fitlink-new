package com.example.fitlink.fitness.repository;

import com.example.fitlink.fitness.model.OAuthState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface OAuthStateRepository extends JpaRepository<OAuthState, Long> {

    /**
     * The callback's only lookup. Deliberately NOT filtered on used_at or
     * expires_at: the service checks those itself so it can tell a
     * replayed state from an expired one from a fabricated one, which
     * are three different things when someone reports a failed connect.
     */
    Optional<OAuthState> findByStateHash(String stateHash);

    /** Housekeeping — this table only ever grows otherwise. */
    @Modifying
    @Query("DELETE FROM OAuthState s WHERE s.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
