package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymPosition;
import com.example.fitlink.gym.model.PositionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GymPositionRepository extends JpaRepository<GymPosition, Long> {

    /** US-03b — coach browses open positions, optionally narrowed by gym city. */
    List<GymPosition> findByStatus(PositionStatus status);

    /** US-03c — gym manages its own posted positions. */
    List<GymPosition> findByGymId(Long gymId);
}
