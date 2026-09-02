package com.example.fitlink.rating.controller;

import jakarta.validation.Valid;
import com.example.fitlink.rating.dto.RatingDtos.GymRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitGymRatingRequest;
import com.example.fitlink.rating.service.GymRatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class GymRatingController {

    private final GymRatingService gymRatingService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /** US-13b */
    /**
     * The service checks the body's client against the rated record, but the
     * guard admits every party to that record — a booking is visible to the
     * client, the coach <em>and</em> the coach's gym manager. So the counterparty
     * could submit the client's rating of them by passing the client's real id,
     * which is the coach-cancel shape applied to reputation. The rater is now
     * the session; a coach or gym calling this is refused outright.
     */
    @PostMapping("/api/class-registrations/{classRegistrationId}/rating")
    public ResponseEntity<GymRatingResponse> submit(
            @PathVariable Long classRegistrationId,
            @Valid @RequestBody SubmitGymRatingRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(gymRatingService.submit(classRegistrationId,
                new SubmitGymRatingRequest(client, request.stars(), request.reviewText())));
    }

    /** The membership counterpart — rated once it has run out. */
    @PostMapping("/api/client-memberships/{clientMembershipId}/rating")
    public ResponseEntity<GymRatingResponse> submitForMembership(
            @PathVariable Long clientMembershipId,
            @Valid @RequestBody SubmitGymRatingRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(gymRatingService.submitForMembership(clientMembershipId,
                        new SubmitGymRatingRequest(client, request.stars(), request.reviewText())));
    }

    @GetMapping("/api/gyms/{gymId}/ratings")
    public ResponseEntity<List<GymRatingResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymRatingService.listForGym(gymId));
    }
}
