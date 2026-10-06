package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymAreaLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GymAreaLinkRepository extends JpaRepository<GymAreaLink, Long> {

    // Hibernate 6: derived methods traversing a @ManyToOne association need
    // an explicit @Query - a derived findByFromAreaId(...) fails at startup.

    /** Every hotspot in one gym's tour, destination fetched — one query for
     *  the whole tour instead of one per area. */
    @Query("""
            SELECT l FROM GymAreaLink l JOIN FETCH l.toArea dest JOIN l.fromArea src
            WHERE src.gym.id = :gymId ORDER BY l.id
            """)
    List<GymAreaLink> findByGymId(@Param("gymId") Long gymId);

    /** The same arrows as {@code [id, fromAreaId, toAreaId]} rows, for the
     *  reachability checks: no entities, so nothing is left managed in the
     *  session when an area is deleted next (its arrows go by DB cascade). */
    @Query("""
            SELECT l.id, l.fromArea.id, l.toArea.id FROM GymAreaLink l
            WHERE l.fromArea.gym.id = :gymId
            """)
    List<Object[]> findEdgesByGymId(@Param("gymId") Long gymId);

    @Query("""
            SELECT COUNT(l) > 0 FROM GymAreaLink l
            WHERE l.fromArea.id = :fromAreaId AND l.toArea.id = :toAreaId AND l.id <> :exceptId
            """)
    boolean existsOther(@Param("fromAreaId") Long fromAreaId, @Param("toAreaId") Long toAreaId,
                        @Param("exceptId") Long exceptId);

    /** Hotspots whose two ends are in different gyms. The service never
     *  writes one; publishing checks anyway. */
    @Query("""
            SELECT COUNT(l) FROM GymAreaLink l
            WHERE l.fromArea.gym.id = :gymId AND l.toArea.gym.id <> :gymId
            """)
    long countCrossGym(@Param("gymId") Long gymId);
}
