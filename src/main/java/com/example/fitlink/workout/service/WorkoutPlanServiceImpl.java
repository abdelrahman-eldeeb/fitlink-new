package com.example.fitlink.workout.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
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
import java.util.Map;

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
    private final NotificationService notificationService;
    private final WorkoutPlanRequestService workoutPlanRequestService;

    @Override
    @Transactional
    public WorkoutPlanResponse assignOrUpdatePlan(Long coachProfileId, Long bookingId, CreateWorkoutPlanRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!booking.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This booking does not belong to that coach.");
        }
        if (booking.isExternal()) {
            // A plan is delivered to the client's FitLink account; there is none.
            throw new ConflictException("Workout plans are for FitLink clients only.");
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

        WorkoutPlan saved = workoutPlanRepository.save(plan);

        // If the client asked for this, the plan existing IS the answer — which
        // is why the request has no separate "accept" step to forget.
        workoutPlanRequestService.fulfilFor(bookingId);

        // The client has no other signal that a plan exists — it appears inside
        // a booking card they'd have to open on the off chance.
        String coachName = booking.getCoach().getUser().getFullName();
        notificationService.notify(booking.getClient().getUser().getId(),
                "Workout plan ready",
                coachName + " added a workout plan for your session on "
                        + booking.getScheduledStart().toLocalDate() + ".",
                "workout.planAssigned",
                Map.of("coach", coachName,
                       "date", booking.getScheduledStart().toLocalDate().toString()));

        return toResponse(saved);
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
