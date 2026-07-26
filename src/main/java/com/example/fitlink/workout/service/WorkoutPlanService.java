package com.example.fitlink.workout.service;

import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;

public interface WorkoutPlanService {

    /** Coach assigns or edits the plan for one specific booking — only
     *  while that booking is still CONFIRMED (upcoming). Upserts: replaces
     *  the existing plan for this booking if one already exists. */
    WorkoutPlanResponse assignOrUpdatePlan(Long coachProfileId, Long bookingId, CreateWorkoutPlanRequest request);

    /** Viewable by coach or client at any time, including after completion. */
    WorkoutPlanResponse getPlanForBooking(Long bookingId);
}
