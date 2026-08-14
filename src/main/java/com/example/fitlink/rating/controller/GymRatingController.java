package com.example.fitlink.rating.controller;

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

    /** US-13b */
    @PostMapping("/api/class-registrations/{classRegistrationId}/rating")
    public ResponseEntity<GymRatingResponse> submit(
            @PathVariable Long classRegistrationId,
            @RequestBody SubmitGymRatingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gymRatingService.submit(classRegistrationId, request));
    }

    /** The membership counterpart — rated once it has run out. */
    @PostMapping("/api/client-memberships/{clientMembershipId}/rating")
    public ResponseEntity<GymRatingResponse> submitForMembership(
            @PathVariable Long clientMembershipId,
            @RequestBody SubmitGymRatingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(gymRatingService.submitForMembership(clientMembershipId, request));
    }

    @GetMapping("/api/gyms/{gymId}/ratings")
    public ResponseEntity<List<GymRatingResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymRatingService.listForGym(gymId));
    }
}
