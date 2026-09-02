package com.example.fitlink.workout.controller;

import jakarta.validation.Valid;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateWorkoutPlanRequestRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.RequestableSessionResponse;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanRequestResponse;
import com.example.fitlink.workout.service.WorkoutPlanRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class WorkoutPlanRequestController {

    private final WorkoutPlanRequestService requestService;

    /** The "which session?" picker — every online session of the client's,
     *  each carrying its own reason when it can't be asked about. */
    @GetMapping("/api/clients/{clientProfileId}/workout-plan-requests/sessions")
    public ResponseEntity<List<RequestableSessionResponse>> listRequestableSessions(
            @PathVariable Long clientProfileId) {
        return ResponseEntity.ok(requestService.listRequestableSessions(clientProfileId));
    }

    @GetMapping("/api/clients/{clientProfileId}/workout-plan-requests")
    public ResponseEntity<List<WorkoutPlanRequestResponse>> listForClient(
            @PathVariable Long clientProfileId) {
        return ResponseEntity.ok(requestService.listForClient(clientProfileId));
    }

    @PostMapping("/api/clients/{clientProfileId}/workout-plan-requests/bookings/{bookingId}")
    public ResponseEntity<WorkoutPlanRequestResponse> request(
            @PathVariable Long clientProfileId, @PathVariable Long bookingId,
            @Valid @RequestBody(required = false) CreateWorkoutPlanRequestRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(requestService.request(clientProfileId, bookingId, request));
    }

    @DeleteMapping("/api/clients/{clientProfileId}/workout-plan-requests/{requestId}")
    public ResponseEntity<Void> cancel(
            @PathVariable Long clientProfileId, @PathVariable Long requestId) {
        requestService.cancel(clientProfileId, requestId);
        return ResponseEntity.noContent().build();
    }

    /** What the coach's bookings list badges off — one call, not one per card. */
    @GetMapping("/api/coaches/{coachProfileId}/workout-plan-requests")
    public ResponseEntity<List<WorkoutPlanRequestResponse>> listPendingForCoach(
            @PathVariable Long coachProfileId) {
        return ResponseEntity.ok(requestService.listPendingForCoach(coachProfileId));
    }
}
