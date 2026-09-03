package com.example.fitlink.auth.repository;

import com.example.fitlink.auth.model.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AuthSessionRepository extends JpaRepository<AuthSession, Long> {

    /** The hot path. By hash and nothing else — no query anywhere takes a raw
     *  token. */
    Optional<AuthSession> findByTokenHash(String tokenHash);

    @Query("""
            SELECT s FROM AuthSession s
            WHERE s.user.id = :userId AND s.revokedAt IS NULL AND s.expiresAt > :now
            ORDER BY s.lastUsedAt DESC NULLS LAST
            """)
    List<AuthSession> findLiveForUser(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    /**
     * Deletes sessions that stopped being usable before {@code cutoff}.
     *
     * <p>Both halves matter. An expired session and a revoked one are equally
     * dead, and only deleting the expired ones would leave every "sign out" and
     * every suspension cascade behind forever — which is most of the rows on a
     * busy account.
     *
     * <p>Rows are kept for a while after death rather than deleted at the
     * boundary, because a dead session is still the answer to "was I signed out
     * or did something else happen", and because {@code revokedReason} is the
     * only record that a suspension cascade ran.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM AuthSession s "
            + "WHERE (s.revokedAt IS NOT NULL AND s.revokedAt < :cutoff) "
            + "   OR (s.revokedAt IS NULL AND s.expiresAt < :cutoff)")
    int deleteDeadBefore(@Param("cutoff") LocalDateTime cutoff);

    /**
     * Kills every session a user has.
     *
     * <p>The lever behind suspension, password change and "sign out
     * everywhere". Written as a bulk UPDATE because the alternative — load
     * them, mutate them, save them — is a race: a session issued between the
     * read and the write survives the very revocation that was meant to catch
     * it.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AuthSession s SET s.revokedAt = :now, s.revokedReason = :reason
            WHERE s.user.id = :userId AND s.revokedAt IS NULL
            """)
    int revokeAllForUser(@Param("userId") Long userId, @Param("now") LocalDateTime now,
                         @Param("reason") String reason);
}
