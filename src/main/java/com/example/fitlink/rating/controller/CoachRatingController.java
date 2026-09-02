package com.example.fitlink.rating.controller;

import jakarta.validation.Valid;
import com.example.fitlink.rating.dto.RatingDtos.CoachRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.ReviewEligibilityResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitCoachRatingRequest;
import com.example.fitlink.rating.service.CoachRatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class CoachRatingController {

    private final CoachRatingService coachRatingService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /** US-13a */
    /**
     * The service checks the body's client against the rated record, but the
     * guard admits every party to that record — a booking is visible to the
     * client, the coach <em>and</em> the coach's gym manager. So the counterparty
     * could submit the client's rating of them by passing the client's real id,
     * which is the coach-cancel shape applied to reputation. The rater is now
     * the session; a coach or gym calling this is refused outright.
     */
    @PostMapping("/api/bookings/{bookingId}/rating")
    public ResponseEntity<CoachRatingResponse> submit(
            @PathVariable Long bookingId,
            @Valid @RequestBody SubmitCoachRatingRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(coachRatingService.submit(bookingId,
                new SubmitCoachRatingRequest(client, request.stars(), request.reviewText())));
    }

    @GetMapping("/api/coaches/{coachProfileId}/ratings")
    public ResponseEntity<List<CoachRatingResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachRatingService.listForCoach(coachProfileId));
    }

    /** Lets the rating popups hide the review box instead of quietly dropping
     *  prose the client has already used up. Either target may be omitted. */
    @GetMapping("/api/clients/{clientProfileId}/review-eligibility")
    public ResponseEntity<ReviewEligibilityResponse> reviewEligibility(
            @PathVariable Long clientProfileId,
            @RequestParam(required = false) Long coachProfileId,
            @RequestParam(required = false) Long gymId) {
        return ResponseEntity.ok(
                coachRatingService.reviewEligibility(clientProfileId, coachProfileId, gymId));
    }
}
