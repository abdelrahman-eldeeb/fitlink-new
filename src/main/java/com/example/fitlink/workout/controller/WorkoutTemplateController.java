package com.example.fitlink.workout.controller;

import com.example.fitlink.workout.dto.WorkoutDtos.ApplyTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.TemplateResponse;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;
import com.example.fitlink.workout.service.WorkoutTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class WorkoutTemplateController {

    private final WorkoutTemplateService workoutTemplateService;

    /** US-07b — save as reusable template. */
    @PostMapping("/api/coaches/{coachProfileId}/workout-templates")
    public ResponseEntity<TemplateResponse> createTemplate(
            @PathVariable Long coachProfileId,
            @RequestBody CreateTemplateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workoutTemplateService.createTemplate(coachProfileId, request));
    }

    @GetMapping("/api/coaches/{coachProfileId}/workout-templates")
    public ResponseEntity<List<TemplateResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(workoutTemplateService.listForCoach(coachProfileId));
    }

    /** US-07b — assign the same template to a new client without recreating it. */
    @PostMapping("/api/coaches/{coachProfileId}/workout-templates/apply")
    public ResponseEntity<WorkoutPlanResponse> applyTemplateToClient(
            @PathVariable Long coachProfileId,
            @RequestBody ApplyTemplateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workoutTemplateService.applyTemplateToClient(coachProfileId, request));
    }
}
