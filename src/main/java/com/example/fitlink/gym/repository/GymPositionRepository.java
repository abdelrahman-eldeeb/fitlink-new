package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymPosition;
import com.example.fitlink.gym.model.PositionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GymPositionRepository extends JpaRepository<GymPosition, Long> {

    List<GymPosition> findByStatus(PositionStatus status);

    /** US-03c — gym manages its own posted positions. */
    List<GymPosition> findByGymId(Long gymId);

    /**
     * US-03b — coach searches open positions by gym city and/or specialty,
     * same conditional-filter pattern as CoachProfileRepository.search().
     * Either filter may be null to skip that condition.
     */
    @Query("""
            SELECT p FROM GymPosition p
            WHERE p.status = com.example.fitlink.gym.model.PositionStatus.OPEN
              AND (:city IS NULL OR p.gym.city = :city)
              AND (:specialtyId IS NULL OR p.specialty.id = :specialtyId)
            """)
    List<GymPosition> search(
            @Param("city") String city,
            @Param("specialtyId") Long specialtyId
    );
}
