package com.example.fitlink.pkg.controller;

import jakarta.validation.Valid;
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
    private final com.example.fitlink.common.util.Discoverability discoverability;

    /** US-16a */
    @PostMapping("/api/coaches/{coachProfileId}/packages")
    public ResponseEntity<CoachPackageResponse> create(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateCoachPackageRequest request) {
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

    @DeleteMapping("/api/packages/{packageId}")
    public ResponseEntity<Void> delete(@PathVariable Long packageId) {
        coachPackageService.delete(packageId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/packages/{packageId}/reactivate")
    public ResponseEntity<CoachPackageResponse> reactivate(@PathVariable Long packageId) {
        return ResponseEntity.ok(coachPackageService.reactivate(packageId));
    }

    /** Gym places an in-person package on behalf of one of its affiliated coaches. */
    @PostMapping("/api/gyms/{gymId}/coaches/{coachProfileId}/packages")
    public ResponseEntity<CoachPackageResponse> createForGymCoach(
            @PathVariable Long gymId,
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateCoachPackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(coachPackageService.createForGymCoach(gymId, coachProfileId, request));
    }

    /** Client-facing "Memberships" panel — every gym-use (in-person) package
     *  from any of this gym's affiliated coaches, combined. */
    @GetMapping("/api/gyms/{gymId}/coach-packages")
    public ResponseEntity<List<CoachPackageResponse>> listGymUsePackages(@PathVariable Long gymId) {
        discoverability.requireVisibleGym(gymId);
        return ResponseEntity.ok(coachPackageService.listGymUsePackages(gymId));
    }
}
