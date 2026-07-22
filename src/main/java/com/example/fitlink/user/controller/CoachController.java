package com.example.fitlink.user.controller;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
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

    @GetMapping("/{coachProfileId}")
    public ResponseEntity<CoachProfileResponse> getById(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.getByCoachProfileId(coachProfileId));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<CoachProfileResponse> getByUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(coachService.getByUserId(userId));
    }

    /**
     * Client discovery — case-insensitive partial match on name OR city.
     * All params are optional; omit them to return every approved coach.
     */
    @GetMapping("/search")
    public ResponseEntity<List<CoachProfileResponse>> search(
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(required = false, defaultValue = "false") boolean onlineOnly) {
        return ResponseEntity.ok(coachService.search(search, specialtyId, onlineOnly));
    }

    @PutMapping("/{coachProfileId}/specialties")
    public ResponseEntity<CoachProfileResponse> updateSpecialties(
            @PathVariable Long coachProfileId,
            @RequestBody UpdateCoachSpecialtiesRequest request) {
        return ResponseEntity.ok(coachService.updateSpecialties(coachProfileId, request));
    }

    @PutMapping("/{coachProfileId}/profile")
    public ResponseEntity<CoachProfileResponse> updateProfile(
            @PathVariable Long coachProfileId,
            @RequestBody UpdateCoachProfileRequest request) {
        return ResponseEntity.ok(coachService.updateProfile(coachProfileId, request));
    }

    @PatchMapping("/{coachProfileId}/acknowledge-rejection")
    public ResponseEntity<CoachProfileResponse> acknowledgeRejection(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachService.acknowledgeRejection(coachProfileId));
    }
}
