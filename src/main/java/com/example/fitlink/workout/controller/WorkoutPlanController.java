package com.example.fitlink.workout.controller;

import jakarta.validation.Valid;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;
import com.example.fitlink.workout.service.WorkoutPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class WorkoutPlanController {

    private final WorkoutPlanService workoutPlanService;

    /** Coach assigns or edits the plan for one booking — only while upcoming. */
    @PutMapping("/api/coaches/{coachProfileId}/bookings/{bookingId}/workout-plan")
    public ResponseEntity<WorkoutPlanResponse> assignOrUpdatePlan(
            @PathVariable Long coachProfileId,
            @PathVariable Long bookingId,
            @Valid @RequestBody CreateWorkoutPlanRequest request) {
        return ResponseEntity.ok(workoutPlanService.assignOrUpdatePlan(coachProfileId, bookingId, request));
    }

    /** Coach or client views the plan for a booking, any time (including after completion). */
    @GetMapping("/api/bookings/{bookingId}/workout-plan")
    public ResponseEntity<WorkoutPlanResponse> getPlanForBooking(@PathVariable Long bookingId) {
        return ResponseEntity.ok(workoutPlanService.getPlanForBooking(bookingId));
    }
}
