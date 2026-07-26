package com.example.fitlink.workout.dto;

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
}
