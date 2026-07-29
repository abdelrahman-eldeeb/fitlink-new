package com.example.fitlink.workout.service;

import com.example.fitlink.workout.dto.WorkoutDtos.SubmitWorkoutLogRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutLogResponse;

/** US-56. */
public interface WorkoutLogService {

    /** Client submits (or replaces) their own exercise log for one booking. */
    WorkoutLogResponse submitLog(Long bookingId, Long clientProfileId, SubmitWorkoutLogRequest request);

    /** Coach or client views the log for a booking, any time it exists. */
    WorkoutLogResponse getLogForBooking(Long bookingId);
}
