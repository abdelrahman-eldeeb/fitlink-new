package com.example.fitlink.workout.controller;

import jakarta.validation.Valid;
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
            @Valid @RequestBody CreateTemplateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workoutTemplateService.createTemplate(coachProfileId, request));
    }

    @GetMapping("/api/coaches/{coachProfileId}/workout-templates")
    public ResponseEntity<List<TemplateResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(workoutTemplateService.listForCoach(coachProfileId));
    }

    /** Until 2026-09-15 a template, once saved, could never be removed. */
    @DeleteMapping("/api/coaches/{coachProfileId}/workout-templates/{templateId}")
    public ResponseEntity<Void> deleteTemplate(
            @PathVariable Long coachProfileId,
            @PathVariable Long templateId) {
        workoutTemplateService.deleteTemplate(coachProfileId, templateId);
        return ResponseEntity.noContent().build();
    }

    /** US-07b — apply a template to one booking's plan without rebuilding it by hand. */
    @PostMapping("/api/coaches/{coachProfileId}/bookings/{bookingId}/workout-plan/apply-template")
    public ResponseEntity<WorkoutPlanResponse> applyTemplateToBooking(
            @PathVariable Long coachProfileId,
            @PathVariable Long bookingId,
            @Valid @RequestBody ApplyTemplateRequest request) {
        return ResponseEntity.ok(workoutTemplateService.applyTemplateToBooking(coachProfileId, bookingId, request));
    }
}
