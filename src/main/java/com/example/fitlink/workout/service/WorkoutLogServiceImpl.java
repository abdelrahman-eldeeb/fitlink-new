package com.example.fitlink.workout.service;

import jakarta.validation.Valid;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.workout.dto.WorkoutDtos.LoggedExerciseItem;
import com.example.fitlink.workout.dto.WorkoutDtos.SubmitWorkoutLogRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutLogResponse;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.workout.model.LoggedExercise;
import com.example.fitlink.workout.model.WorkoutLog;
import com.example.fitlink.workout.repository.WorkoutLogRepository;
import com.example.fitlink.workout.repository.WorkoutPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * US-56 — a client's own log of what they actually did in a session, gated
 * only on the session having started (logging itself is optional - the
 * client just doesn't submit one if they don't want to, no separate coach
 * opt-in needed). Upsert, mirroring WorkoutPlanServiceImpl's "replace on
 * resubmit" pattern.
 */
@Service
@RequiredArgsConstructor
class WorkoutLogServiceImpl implements WorkoutLogService {

    private final WorkoutLogRepository workoutLogRepository;
    private final WorkoutPlanRepository workoutPlanRepository;
    private final BookingRepository bookingRepository;

    @Override
    @Transactional
    public WorkoutLogResponse submitLog(Long bookingId, Long clientProfileId, SubmitWorkoutLogRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        // An external booking (phase_bq) has no client, so it is nobody's here.
        if (booking.getClient() == null || !booking.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This booking does not belong to that client.");
        }
        boolean sessionStarted = booking.getStatus() == BookingStatus.COMPLETED
                || (booking.getStatus() == BookingStatus.CONFIRMED
                    && !booking.getScheduledStart().isAfter(LocalDateTime.now()));
        if (!sessionStarted) {
            throw new ConflictException("You can log exercises once the session has started.");
        }
        requireLoggableWithoutPlan(booking);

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

    /**
     * A client may write their own log from scratch for an in-person session,
     * but not for an online one.
     *
     * An online session *is* the plan — there is no room and no equipment, only
     * the programme the coach was supposed to write. The platform already
     * treats a plan-less online session as the coach's failure and refunds the
     * client for it (PenaltyServiceImpl.chargeCoachForMissingOnlinePlan), so
     * letting the client quietly log one themselves would paper over the very
     * thing that compensation exists to catch.
     *
     * With a plan present, online logs are fine: the client is recording what
     * they actually did against what was prescribed.
     */
    private void requireLoggableWithoutPlan(Booking booking) {
        boolean online = booking.getAvailabilitySlot() != null
                && booking.getAvailabilitySlot().getDeliveryMode() == DeliveryMode.ONLINE;
        if (online && workoutPlanRepository.findByBookingId(booking.getId()).isEmpty()) {
            throw new ConflictException(
                    "This online session has no workout plan from your coach, so there is nothing"
                    + " to log against. Report the missing plan instead — you're refunded for it.");
        }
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
            @Valid @RequestBody SubmitWorkoutLogRequest request) {
        return ResponseEntity.ok(workoutLogService.submitLog(bookingId, clientProfileId, request));
    }

    /** Coach or client views the log for a booking. */
    @GetMapping("/api/bookings/{bookingId}/workout-log")
    public ResponseEntity<WorkoutLogResponse> getLogForBooking(@PathVariable Long bookingId) {
        return ResponseEntity.ok(workoutLogService.getLogForBooking(bookingId));
    }
}
