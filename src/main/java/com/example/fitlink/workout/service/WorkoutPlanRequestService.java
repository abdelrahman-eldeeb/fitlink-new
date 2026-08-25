package com.example.fitlink.workout.service;

import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequestRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.RequestableSessionResponse;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanRequestResponse;

import java.util.List;

public interface WorkoutPlanRequestService {

    /** Every online session of the client's the picker could offer, each
     *  carrying its own reason when it can't be asked about. */
    List<RequestableSessionResponse> listRequestableSessions(Long clientProfileId);

    /** Client asks for a plan on one booked session. */
    WorkoutPlanRequestResponse request(Long clientProfileId, Long bookingId,
                                       CreateWorkoutPlanRequestRequest request);

    List<WorkoutPlanRequestResponse> listForClient(Long clientProfileId);

    /** Withdraw a request the coach hasn't answered yet. */
    void cancel(Long clientProfileId, Long requestId);

    /** The coach's badge feed: their sessions still waiting on a plan. */
    List<WorkoutPlanRequestResponse> listPendingForCoach(Long coachProfileId);

    /** Marks the booking's request answered, if one was open. Called by the
     *  plan write path — never exposed, so a request can only be fulfilled by
     *  a plan actually existing. */
    void fulfilFor(Long bookingId);
}
