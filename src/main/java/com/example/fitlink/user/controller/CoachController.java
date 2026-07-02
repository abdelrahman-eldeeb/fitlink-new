package com.example.fitlink.user.controller;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;
import com.example.fitlink.user.service.CoachService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coaches")
@RequiredArgsConstructor
public class CoachController {

    private final CoachService coachService;

    /**
     * US-03a — client discovery by location, specialty, and online availability.
     * @RequestParam reads query string values, e.g.
     * GET /api/coaches/search?city=Alexandria&specialtyId=3
     * required=false means the param is optional; defaultValue applies if
     * it's missing entirely from the URL.
     */
    @GetMapping("/search")
    public ResponseEntity<List<CoachProfileResponse>> search(
            @RequestParam(required = false) String city,
            @RequestParam(required = false, defaultValue = "false") boolean onlineOnly,
            @RequestParam(required = false) Long specialtyId) {
        return ResponseEntity.ok(coachService.search(city, onlineOnly, specialtyId));
    }

    @GetMapping("/{coachProfileId}")
    public ResponseEntity<CoachProfileResponse> getCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.getByCoachProfileId(coachProfileId));
    }

    /** Resolves a logged-in coach's own coachProfileId from their userId. */
    @GetMapping("/by-user/{userId}")
    public ResponseEntity<CoachProfileResponse> getByUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(coachService.getByUserId(userId));
    }

    /** Sets which specialties this coach offers - PUT (not PATCH) because
     *  it replaces the whole set, not a partial update. Needed before
     *  GET /search?specialtyId=... can ever return this coach. */
    @PutMapping("/{coachProfileId}/specialties")
    public ResponseEntity<CoachProfileResponse> updateSpecialties(
            @PathVariable Long coachProfileId,
            @RequestBody UpdateCoachSpecialtiesRequest request) {
        return ResponseEntity.ok(coachService.updateSpecialties(coachProfileId, request));
    }

    @PatchMapping("/{coachProfileId}/acknowledge-rejection")
    public ResponseEntity<CoachProfileResponse> acknowledgeRejection(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.acknowledgeRejection(coachProfileId));
    }
}
