package com.example.fitlink.workout.repository;

import com.example.fitlink.workout.model.WorkoutLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WorkoutLogRepository extends JpaRepository<WorkoutLog, Long> {

    Optional<WorkoutLog> findByBookingId(Long bookingId);
}
