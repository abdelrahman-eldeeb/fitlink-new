package com.example.fitlink.rating.controller;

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

    /** US-13a */
    @PostMapping("/api/bookings/{bookingId}/rating")
    public ResponseEntity<CoachRatingResponse> submit(
            @PathVariable Long bookingId,
            @RequestBody SubmitCoachRatingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(coachRatingService.submit(bookingId, request));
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
