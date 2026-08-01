package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymAreaLink;
import com.example.fitlink.gym.model.TourDirection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GymAreaLinkRepository extends JpaRepository<GymAreaLink, Long> {

    // Hibernate 6: derived methods traversing a @ManyToOne association need
    // an explicit @Query - a derived findByFromAreaId(...) fails at startup.
    @Query("SELECT l FROM GymAreaLink l WHERE l.fromArea.id = :fromAreaId ORDER BY l.id")
    List<GymAreaLink> findByFromAreaId(@Param("fromAreaId") Long fromAreaId);

    @Query("SELECT l FROM GymAreaLink l WHERE l.fromArea.id = :fromAreaId AND l.direction = :direction")
    Optional<GymAreaLink> findByFromAreaIdAndDirection(
            @Param("fromAreaId") Long fromAreaId, @Param("direction") TourDirection direction);
}
