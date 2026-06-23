package com.example.fitlink.workout.controller;

import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;
import com.example.fitlink.workout.service.WorkoutPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class WorkoutPlanController {

    private final WorkoutPlanService workoutPlanService;

    /** US-07a */
    @PostMapping("/api/coaches/{coachProfileId}/workout-plans")
    public ResponseEntity<WorkoutPlanResponse> createPlan(
            @PathVariable Long coachProfileId,
            @RequestBody CreateWorkoutPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workoutPlanService.createPlan(coachProfileId, request));
    }

    /** Client views their currently assigned plan. */
    @GetMapping("/api/clients/{clientProfileId}/workout-plans/active")
    public ResponseEntity<WorkoutPlanResponse> getActivePlan(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(workoutPlanService.getActivePlanForClient(clientProfileId));
    }

    @PatchMapping("/api/workout-plans/{planId}/deactivate")
    public ResponseEntity<Void> deactivatePlan(@PathVariable Long planId) {
        workoutPlanService.deactivatePlan(planId);
        return ResponseEntity.noContent().build();
    }
}
