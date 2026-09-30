package com.example.fitlink.gym.controller;

import jakarta.validation.Valid;
import com.example.fitlink.gym.dto.GymDtos.*;
import com.example.fitlink.common.geo.LocationRequest;
import com.example.fitlink.common.geo.NearbyQuery;
import com.example.fitlink.gym.service.GymService;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.SetCoachSessionShareRequest;
import com.example.fitlink.user.service.CoachService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/gyms")
@RequiredArgsConstructor
public class GymController {

    private final GymService gymService;
    private final CoachService coachService;

    @GetMapping("/{gymId}/coaches")
    public ResponseEntity<List<CoachProfileResponse>> listAffiliatedCoaches(@PathVariable Long gymId) {
        return ResponseEntity.ok(coachService.listByGym(gymId));
    }

    @PatchMapping("/{gymId}/coaches/{coachProfileId}/remove")
    public ResponseEntity<CoachProfileResponse> removeCoach(
            @PathVariable Long gymId, @PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.removeFromGym(gymId, coachProfileId));
    }

    /** What this coach keeps of each session price (the rest is the gym's cut). */
    @PatchMapping("/{gymId}/coaches/{coachProfileId}/session-share")
    public ResponseEntity<CoachProfileResponse> setCoachSessionShare(
            @PathVariable Long gymId, @PathVariable Long coachProfileId,
            @Valid @RequestBody SetCoachSessionShareRequest request) {
        return ResponseEntity.ok(coachService.setSessionShare(gymId, coachProfileId, request));
    }

    @PostMapping("/register")
    public ResponseEntity<GymResponse> registerGym(@Valid @RequestBody RegisterGymRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gymService.registerGym(request));
    }

    @GetMapping("/{gymId}")
    public ResponseEntity<GymResponse> getGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymService.getGym(gymId));
    }

    @GetMapping("/manager/{userId}")
    public ResponseEntity<GymResponse> getByManagerUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(gymService.getByManagerUserId(userId));
    }

    /**
     * Client discovery — case-insensitive partial match on gym name; city and
     * classTypeId (a SessionType id) are independent Refine filters.
     * Omit params to return every approved gym.
     */
    @GetMapping("/search")
    public ResponseEntity<List<GymResponse>> search(
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Long classTypeId,
            // The client's current position — search input only, never stored.
            // See NearbyQuery for what radiusKm and sort=distance do.
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) String sort) {
        return ResponseEntity.ok(gymService.search(search, city, classTypeId,
                NearbyQuery.of(latitude, longitude, radiusKm, sort)));
    }

    /**
     * Approved gyms, narrowly: id, name and city. Coach sign-up uses it to pick
     * an employing gym and "where you trained" before any account exists, so it
     * is public ({@code SecurityConfig.PUBLIC_READS}) — which is exactly why it
     * is not {@code /search}, whose GymResponse carries approval and rejection
     * fields no stranger should read.
     */
    @GetMapping("/directory")
    public ResponseEntity<List<GymDirectoryEntry>> directory(
            @RequestParam(required = false, defaultValue = "") String search) {
        return ResponseEntity.ok(gymService.directory(search));
    }

    @PatchMapping("/{gymId}")
    public ResponseEntity<GymResponse> updateGym(
            @PathVariable Long gymId,
            @Valid @RequestBody UpdateGymRequest request) {
        return ResponseEntity.ok(gymService.updateGym(gymId, request));
    }

    /** The gym's own fixed location. Owner-only like every gym write
     *  (RolePolicy "/api/gyms/**" GYM + OwnershipGuard on {gymId}). */
    @PutMapping("/{gymId}/location")
    public ResponseEntity<GymResponse> updateLocation(
            @PathVariable Long gymId,
            @RequestBody LocationRequest request) {
        return ResponseEntity.ok(gymService.updateLocation(gymId, request));
    }

    @PatchMapping("/{gymId}/acknowledge-rejection")
    public ResponseEntity<GymResponse> acknowledgeRejection(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymService.acknowledgeRejection(gymId));
    }
}
