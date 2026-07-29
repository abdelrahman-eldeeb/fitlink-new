package com.example.fitlink.workout.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class WorkoutDtos {

    private WorkoutDtos() {
    }

    /** Shared exercise shape used by both plans and templates. */
    public record ExerciseItem(
            String name,
            Integer sets,
            Integer reps,
            Integer restSeconds,
            String notes,
            Integer orderIndex
    ) {
    }

    /** Coach assigns a structured plan to one specific booked session —
     *  only allowed while that booking is still upcoming (CONFIRMED). */
    public record CreateWorkoutPlanRequest(
            String name,
            String notes,
            List<ExerciseItem> exercises
    ) {
    }

    public record WorkoutPlanResponse(
            Long id,
            Long bookingId,
            String name,
            String notes,
            List<ExerciseItem> exercises
    ) {
    }

    /** US-07b — coach saves a reusable template, not tied to any client. */
    public record CreateTemplateRequest(
            String name,
            List<ExerciseItem> exercises
    ) {
    }

    public record TemplateResponse(
            Long id,
            String name,
            List<ExerciseItem> exercises
    ) {
    }

    /** US-07b — coach clones a template into a fresh plan for a given booking. */
    public record ApplyTemplateRequest(
            Long templateId
    ) {
    }

    /** US-56 — one exercise line item within a client's own WorkoutLog. */
    public record LoggedExerciseItem(
            String name,
            Integer sets,
            Integer reps,
            BigDecimal weight,
            String notes,
            Integer orderIndex
    ) {
    }

    /** US-56 — client submits (or replaces) their own record of what they
     *  actually did in a session. If a coach WorkoutPlan already exists for
     *  the booking, the client is expected to have pre-filled these from it;
     *  otherwise they're entered freeform, same shape as a coach's plan. */
    public record SubmitWorkoutLogRequest(
            List<LoggedExerciseItem> exercises
    ) {
    }

    public record WorkoutLogResponse(
            Long id,
            Long bookingId,
            List<LoggedExerciseItem> exercises,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
    }
}
