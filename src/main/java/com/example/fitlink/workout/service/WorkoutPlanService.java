package com.example.fitlink.workout.service;

import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;

public interface WorkoutPlanService {

    /** US-07a — coach creates and assigns a structured plan to one specific client. */
    WorkoutPlanResponse createPlan(Long coachProfileId, CreateWorkoutPlanRequest request);

    /** A client has at most one active plan at a time to avoid ambiguity. */
    WorkoutPlanResponse getActivePlanForClient(Long clientProfileId);

    void deactivatePlan(Long planId);
}
