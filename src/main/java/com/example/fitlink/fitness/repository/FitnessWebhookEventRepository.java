package com.example.fitlink.fitness.repository;

import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.FitnessWebhookEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

public interface FitnessWebhookEventRepository extends JpaRepository<FitnessWebhookEvent, Long> {

    /** One provider's pending events, oldest first, so a create is applied
     *  before the update that follows it. Per provider: each provider's
     *  processor understands only its own events. */
    @Query("SELECT e FROM FitnessWebhookEvent e WHERE e.status = 'PENDING' AND e.provider = :provider "
            + "ORDER BY e.receivedAt, e.id")
    List<FitnessWebhookEvent> findPending(@Param("provider") FitnessProviderType provider, Pageable page);

    /** Stores an event unless the same one (Strava retries) is already stored. */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO fitness_webhook_events (provider, object_type, object_id, aspect_type, owner_id,
                updates, event_time, received_at, status, attempts)
            VALUES (:provider, :objectType, :objectId, :aspect, :ownerId, :updates, :eventTime, now(), 'PENDING', 0)
            ON CONFLICT (provider, object_type, object_id, aspect_type, owner_id, event_time) DO NOTHING
            """, nativeQuery = true)
    int insertIfNew(@Param("provider") String provider, @Param("objectType") String objectType,
                    @Param("objectId") String objectId, @Param("aspect") String aspect,
                    @Param("ownerId") String ownerId, @Param("updates") String updates,
                    @Param("eventTime") LocalDateTime eventTime);

    @Query("SELECT count(e) FROM FitnessWebhookEvent e WHERE e.status = 'PENDING' AND e.provider = :provider "
            + "AND e.ownerId = :ownerId")
    long countPendingFor(@Param("provider") FitnessProviderType provider, @Param("ownerId") String ownerId);

    /** A WHOOP delivery, stored once however often WHOOP retries it (same trace id). */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO fitness_webhook_events (provider, object_type, object_id, aspect_type, owner_id,
                trace_id, received_at, status, attempts)
            VALUES (:provider, :objectType, :objectId, :aspect, :ownerId, :traceId, now(), 'PENDING', 0)
            ON CONFLICT (provider, trace_id) WHERE trace_id IS NOT NULL DO NOTHING
            """, nativeQuery = true)
    int insertTracedIfNew(@Param("provider") String provider, @Param("objectType") String objectType,
                          @Param("objectId") String objectId, @Param("aspect") String aspect,
                          @Param("ownerId") String ownerId, @Param("traceId") String traceId);

    /** Housekeeping: settled events are only a short-lived log. */
    @Modifying
    @Transactional
    @Query("DELETE FROM FitnessWebhookEvent e WHERE e.status <> 'PENDING' AND e.receivedAt < :cutoff")
    int deleteSettledBefore(@Param("cutoff") LocalDateTime cutoff);
}
