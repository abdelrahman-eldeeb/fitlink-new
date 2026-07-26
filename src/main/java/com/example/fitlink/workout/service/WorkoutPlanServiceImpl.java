package com.example.fitlink.workout.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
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
 * A workout plan now belongs to exactly one booking (one session), not
 * generically to a client — assignOrUpdatePlan() enforces the booking is
 * still CONFIRMED (upcoming) before allowing a create or edit; once the
 * session completes, the plan is frozen and only viewable via
 * getPlanForBooking().
 */
@Service
@RequiredArgsConstructor
public class WorkoutPlanServiceImpl implements WorkoutPlanService {

    private final WorkoutPlanRepository workoutPlanRepository;
    private final BookingRepository bookingRepository;

    @Override
    @Transactional
    public WorkoutPlanResponse assignOrUpdatePlan(Long coachProfileId, Long bookingId, CreateWorkoutPlanRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!booking.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This booking does not belong to that coach.");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException(
                    "A workout plan can only be assigned or edited while the session is upcoming.");
        }

        // Upsert: replace the existing plan for this booking if one exists.
        WorkoutPlan plan = workoutPlanRepository.findByBookingId(bookingId).orElseGet(() -> WorkoutPlan.builder()
                .booking(booking)
                .coach(booking.getCoach())
                .client(booking.getClient())
                .build());
        plan.setName(request.name());
        plan.setNotes(request.notes());
        plan.getExercises().clear();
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

    @Override
    @Transactional(readOnly = true)
    public WorkoutPlanResponse getPlanForBooking(Long bookingId) {
        WorkoutPlan plan = workoutPlanRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No workout plan assigned for booking: " + bookingId));
        return toResponse(plan);
    }

    private WorkoutPlanResponse toResponse(WorkoutPlan plan) {
        List<ExerciseItem> exerciseItems = plan.getExercises().stream()
                .map(e -> new ExerciseItem(e.getName(), e.getSets(), e.getReps(), e.getRestSeconds(),
                        e.getNotes(), e.getOrderIndex()))
                .toList();
        return new WorkoutPlanResponse(plan.getId(), plan.getBooking().getId(), plan.getName(), plan.getNotes(),
                exerciseItems);
    }
}
