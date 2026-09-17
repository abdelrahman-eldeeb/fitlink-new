package com.example.fitlink.workout.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class WorkoutDtos {

    private WorkoutDtos() {
    }

    /** Shared exercise shape used by both plans and templates. The constraints
     *  only run where a request cascades into its list with {@code @Valid}. */
    public record ExerciseItem(
            @NotBlank(message = "Give every exercise a name.")
            @Size(max = 150, message = "An exercise name can be at most 150 characters.")
            String name,
            @Positive(message = "Sets must be at least 1.") Integer sets,
            @Positive(message = "Reps must be at least 1.") Integer reps,
            @PositiveOrZero(message = "Rest can't be negative.") Integer restSeconds,
            @Size(max = 500, message = "Exercise notes can be at most 500 characters.") String notes,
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

    /** US-07b — coach saves a reusable template, not tied to any client.
     *  Until 2026-09-15 nothing here was checked, and the coach click-through
     *  saved a template whose exercise had no name (HANDOFF §0.0). */
    public record CreateTemplateRequest(
            @NotBlank(message = "Give the template a name.")
            @Size(max = 150, message = "A template name can be at most 150 characters.")
            String name,
            @NotEmpty(message = "Add at least one exercise to the template.")
            @Valid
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

    // ── Workout plan requests ────────────────────────────────────────────
    // The client's side of "write me a plan for this session". Only offered on
    // online sessions — see phase_ae_workout_plan_requests.sql.

    /** Client asks their coach to write the plan for one booked session. The
     *  booking is in the path, so all that travels in the body is the note. */
    public record CreateWorkoutPlanRequestRequest(String note) {
    }

    public record WorkoutPlanRequestResponse(
            Long id,
            Long bookingId,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            String status,          // PENDING | FULFILLED
            String note,
            LocalDateTime scheduledStart,
            LocalDateTime createdAt,
            LocalDateTime respondedAt
    ) {
    }

    /**
     * One of the client's sessions as the "which session?" picker sees it,
     * plus why it can't be picked when it can't.
     *
     * <p>The server decides eligibility rather than the screen re-deriving it:
     * online-ness, whether the session is still upcoming, whether a plan is
     * already written and whether one has already been asked for are four rules
     * the write path enforces anyway, and a picker that disagreed with it would
     * offer a session that then bounced.
     */
    public record RequestableSessionResponse(
            Long bookingId,
            Long coachProfileId,
            String coachName,
            LocalDateTime scheduledStart,
            String sessionType,
            /** Null when the session can be asked about. */
            String blockedReason,
            /** True once a plan exists — the client wants to read it, not ask
             *  for it. */
            Boolean hasPlan,
            Boolean hasPendingRequest
    ) {
    }
}
