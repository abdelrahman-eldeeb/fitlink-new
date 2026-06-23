package com.example.fitlink.workout.repository;

import com.example.fitlink.workout.model.WorkoutPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkoutPlanRepository extends JpaRepository<WorkoutPlan, Long> {

    /** US-09a/workout viewing — a client's single currently active plan. */
    Optional<WorkoutPlan> findByClientIdAndIsActiveTrue(Long clientProfileId);

    List<WorkoutPlan> findByCoachIdOrderByCreatedAtDesc(Long coachProfileId);
}
