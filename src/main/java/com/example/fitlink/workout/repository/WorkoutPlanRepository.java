package com.example.fitlink.workout.repository;

import com.example.fitlink.workout.model.WorkoutPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WorkoutPlanRepository extends JpaRepository<WorkoutPlan, Long> {

    @Query("SELECT w FROM WorkoutPlan w WHERE w.booking.id = :bookingId")
    Optional<WorkoutPlan> findByBookingId(@Param("bookingId") Long bookingId);

    @Query("SELECT w FROM WorkoutPlan w WHERE w.coach.id = :coachProfileId ORDER BY w.createdAt DESC")
    List<WorkoutPlan> findByCoachIdOrderByCreatedAtDesc(@Param("coachProfileId") Long coachProfileId);
}
