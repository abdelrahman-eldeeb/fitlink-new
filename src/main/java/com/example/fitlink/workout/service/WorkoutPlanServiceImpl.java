package com.example.fitlink.workout.service;

import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.ExerciseItem;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;
import com.example.fitlink.workout.model.Exercise;
import com.example.fitlink.workout.model.WorkoutPlan;
import com.example.fitlink.workout.repository.WorkoutPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * US-07a - the important invariant this class enforces: a client has AT
 * MOST ONE active plan at any time. createPlan() deactivates whatever was
 * active before assigning the new one, so "the client's current plan" is
 * always an unambiguous single answer (see getActivePlanForClient).
 */
@Service
@RequiredArgsConstructor
public class WorkoutPlanServiceImpl implements WorkoutPlanService {

    private final WorkoutPlanRepository workoutPlanRepository;
    private final BookingRepository bookingRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public WorkoutPlanResponse createPlan(Long coachProfileId, CreateWorkoutPlanRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));
        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client profile not found: " + request.clientProfileId()));

        // Workout plans are for online sessions only - verify the coach has
        // at least one confirmed ONLINE booking with this client.
        boolean hasOnlineSession = bookingRepository
                .existsByCoachIdAndClientIdAndSessionType(
                        coachProfileId, request.clientProfileId(), SessionType.ONLINE);
        if (!hasOnlineSession) {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "Workout plans can only be assigned for online session clients. " +
                    "This client has no confirmed online sessions with you.");
        }

        // Deactivate any existing active plan so the client always has exactly one.
        workoutPlanRepository.findByClientIdAndIsActiveTrue(client.getId())
                .ifPresent(existing -> {
                    existing.setIsActive(false);
                    workoutPlanRepository.save(existing);
                });

        WorkoutPlan plan = WorkoutPlan.builder()
                .coach(coach)
                .client(client)
                .name(request.name())
                .notes(request.notes())
                .isActive(true)
                .build();

        for (ExerciseItem item : request.exercises()) {
            plan.getExercises().add(Exercise.builder()
                    .workoutPlan(plan)
                    .name(item.name())
                    .sets(item.sets())
                    .reps(item.reps())
                    .restSeconds(item.restSeconds())
                    .notes(item.notes())
                    .orderIndex(item.orderIndex())
                    .build());
        }

        return toResponse(workoutPlanRepository.save(plan));
    }

    /** This is the exact method that threw "Cannot lazily initialize
     *  collection of role WorkoutPlan.exercises" - toResponse() below reads
     *  plan.getExercises(), a lazy @OneToMany collection, and with
     *  open-in-view=false there's no fallback session to fetch it once the
     *  repository call above returns. */
    @Override
    @Transactional(readOnly = true)
    public WorkoutPlanResponse getActivePlanForClient(Long clientProfileId) {
        WorkoutPlan plan = workoutPlanRepository.findByClientIdAndIsActiveTrue(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No active workout plan for client: " + clientProfileId));
        return toResponse(plan);
    }

    @Override
    @Transactional
    public void deactivatePlan(Long planId) {
        WorkoutPlan plan = workoutPlanRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Workout plan not found: " + planId));
        plan.setIsActive(false);
        workoutPlanRepository.save(plan);
    }

    private WorkoutPlanResponse toResponse(WorkoutPlan plan) {
        List<ExerciseItem> exerciseItems = plan.getExercises().stream()
                .map(e -> new ExerciseItem(e.getName(), e.getSets(), e.getReps(), e.getRestSeconds(),
                        e.getNotes(), e.getOrderIndex()))
                .toList();
        return new WorkoutPlanResponse(plan.getId(), plan.getName(), plan.getNotes(), plan.getIsActive(),
                exerciseItems);
    }
}
