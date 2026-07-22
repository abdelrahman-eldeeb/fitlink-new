package com.example.fitlink.rating.controller;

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

    @PostMapping("/api/client-packages/{clientPackageId}/rating")
    public ResponseEntity<PackageRatingResponse> submit(
            @PathVariable Long clientPackageId,
            @RequestBody SubmitPackageRatingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(packageRatingService.submit(clientPackageId, request));
    }

    @GetMapping("/api/coaches/{coachProfileId}/package-ratings")
    public ResponseEntity<List<PackageRatingResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(packageRatingService.listForCoach(coachProfileId));
    }
}
