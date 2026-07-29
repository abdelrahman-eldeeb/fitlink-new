package com.example.fitlink.workout.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.workout.dto.WorkoutDtos.LoggedExerciseItem;
import com.example.fitlink.workout.dto.WorkoutDtos.SubmitWorkoutLogRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutLogResponse;
import com.example.fitlink.workout.model.LoggedExercise;
import com.example.fitlink.workout.model.WorkoutLog;
import com.example.fitlink.workout.repository.WorkoutLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * US-56 — a client's own log of what they actually did in a session,
 * gated on the coach having opted in (CoachProfile.allowClientWorkoutLogging)
 * and the session having started. Upsert, mirroring WorkoutPlanServiceImpl's
 * "replace on resubmit" pattern.
 */
@Service
@RequiredArgsConstructor
class WorkoutLogServiceImpl implements WorkoutLogService {

    private final WorkoutLogRepository workoutLogRepository;
    private final BookingRepository bookingRepository;

    @Override
    @Transactional
    public WorkoutLogResponse submitLog(Long bookingId, Long clientProfileId, SubmitWorkoutLogRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!booking.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This booking does not belong to that client.");
        }
        if (!Boolean.TRUE.equals(booking.getCoach().getAllowClientWorkoutLogging())) {
            throw new ConflictException("Your coach hasn't enabled exercise logging for sessions.");
        }
        boolean sessionStarted = booking.getStatus() == BookingStatus.COMPLETED
                || (booking.getStatus() == BookingStatus.CONFIRMED
                    && !booking.getScheduledStart().isAfter(LocalDateTime.now()));
        if (!sessionStarted) {
            throw new ConflictException("You can log exercises once the session has started.");
        }

        WorkoutLog log = workoutLogRepository.findByBookingId(bookingId).orElseGet(() -> WorkoutLog.builder()
                .booking(booking)
                .client(booking.getClient())
                .build());
        log.getExercises().clear();
        for (LoggedExerciseItem item : request.exercises()) {
            log.getExercises().add(LoggedExercise.builder()
                    .workoutLog(log)
                    .name(item.name())
                    .sets(item.sets())
                    .reps(item.reps())
                    .weight(item.weight())
                    .notes(item.notes())
                    .orderIndex(item.orderIndex())
                    .build());
        }
        log.setUpdatedAt(LocalDateTime.now());

        return toResponse(workoutLogRepository.save(log));
    }

    @Override
    @Transactional(readOnly = true)
    public WorkoutLogResponse getLogForBooking(Long bookingId) {
        WorkoutLog log = workoutLogRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("No workout log for booking: " + bookingId));
        return toResponse(log);
    }

    private WorkoutLogResponse toResponse(WorkoutLog log) {
        List<LoggedExerciseItem> items = log.getExercises().stream()
                .map(e -> new LoggedExerciseItem(e.getName(), e.getSets(), e.getReps(), e.getWeight(),
                        e.getNotes(), e.getOrderIndex()))
                .toList();
        return new WorkoutLogResponse(log.getId(), log.getBooking().getId(), items, log.getCreatedAt(), log.getUpdatedAt());
    }
}

@RestController
@RequiredArgsConstructor
class WorkoutLogController {

    private final WorkoutLogService workoutLogService;

    /** Client submits or replaces their own log for one booking. */
    @PutMapping("/api/clients/{clientProfileId}/bookings/{bookingId}/workout-log")
    public ResponseEntity<WorkoutLogResponse> submitLog(
            @PathVariable Long clientProfileId,
            @PathVariable Long bookingId,
            @RequestBody SubmitWorkoutLogRequest request) {
        return ResponseEntity.ok(workoutLogService.submitLog(bookingId, clientProfileId, request));
    }

    /** Coach or client views the log for a booking. */
    @GetMapping("/api/bookings/{bookingId}/workout-log")
    public ResponseEntity<WorkoutLogResponse> getLogForBooking(@PathVariable Long bookingId) {
        return ResponseEntity.ok(workoutLogService.getLogForBooking(bookingId));
    }
}
