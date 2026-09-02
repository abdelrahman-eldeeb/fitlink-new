package com.example.fitlink.rating.controller;

import jakarta.validation.Valid;
import com.example.fitlink.rating.dto.RatingDtos.PackageRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitPackageRatingRequest;
import com.example.fitlink.rating.service.PackageRatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PackageRatingController {

    private final PackageRatingService packageRatingService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /** The rater comes from the session — see CoachRatingController.submit for
     *  why the service's own check was not enough on its own. */
    @PostMapping("/api/client-packages/{clientPackageId}/rating")
    public ResponseEntity<PackageRatingResponse> submit(
            @PathVariable Long clientPackageId,
            @Valid @RequestBody SubmitPackageRatingRequest request) {
        Long client = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).body(packageRatingService.submit(clientPackageId,
                new SubmitPackageRatingRequest(client, request.stars(), request.reviewText())));
    }

    @GetMapping("/api/coaches/{coachProfileId}/package-ratings")
    public ResponseEntity<List<PackageRatingResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(packageRatingService.listForCoach(coachProfileId));
    }
}
