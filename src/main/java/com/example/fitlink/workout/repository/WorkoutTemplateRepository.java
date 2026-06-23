package com.example.fitlink.workout.repository;

import com.example.fitlink.workout.model.WorkoutTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkoutTemplateRepository extends JpaRepository<WorkoutTemplate, Long> {

    List<WorkoutTemplate> findByCoachIdOrderByCreatedAtDesc(Long coachProfileId);
}
