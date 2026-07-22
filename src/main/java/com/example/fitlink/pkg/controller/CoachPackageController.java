package com.example.fitlink.pkg.controller;

import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CreateCoachPackageRequest;
import com.example.fitlink.pkg.service.CoachPackageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class CoachPackageController {

    private final CoachPackageService coachPackageService;

    /** US-16a */
    @PostMapping("/api/coaches/{coachProfileId}/packages")
    public ResponseEntity<CoachPackageResponse> create(
            @PathVariable Long coachProfileId,
            @RequestBody CreateCoachPackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(coachPackageService.create(coachProfileId, request));
    }

    @GetMapping("/api/coaches/{coachProfileId}/packages")
    public ResponseEntity<List<CoachPackageResponse>> list(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachPackageService.listForCoach(coachProfileId));
    }

    @PatchMapping("/api/packages/{packageId}/deactivate")
    public ResponseEntity<CoachPackageResponse> deactivate(@PathVariable Long packageId) {
        return ResponseEntity.ok(coachPackageService.deactivate(packageId));
    }

    /** Gym places an in-person package on behalf of one of its affiliated coaches. */
    @PostMapping("/api/gyms/{gymId}/coaches/{coachProfileId}/packages")
    public ResponseEntity<CoachPackageResponse> createForGymCoach(
            @PathVariable Long gymId,
            @PathVariable Long coachProfileId,
            @RequestBody CreateCoachPackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(coachPackageService.createForGymCoach(gymId, coachProfileId, request));
    }
}
