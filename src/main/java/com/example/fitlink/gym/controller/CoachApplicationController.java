package com.example.fitlink.gym.controller;

import jakarta.validation.Valid;
import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.gym.dto.GymDtos.CoachApplicationResponse;
import com.example.fitlink.gym.dto.GymDtos.ReviewApplicationRequest;
import com.example.fitlink.gym.service.CoachApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class CoachApplicationController {

    private final CoachApplicationService coachApplicationService;
    private final SessionOwnership sessionOwnership;

    /** US-03b — coach applies to a gym's open position.
     *
     *  <p>The position in the path is open to any coach — applying is how the
     *  relationship starts, so there is nothing for OwnershipGuard to check —
     *  and the guard reads no query parameters anyway. That left
     *  {@code coachProfileId} deciding whose name went on the application, so
     *  any signed-in coach could apply to a gym as a rival. Pinned to the
     *  session, same as class registration. */
    @PostMapping("/api/positions/{positionId}/applications")
    public ResponseEntity<CoachApplicationResponse> apply(
            @PathVariable Long positionId,
            @RequestParam(required = false) Long coachProfileId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(coachApplicationService.apply(
                        positionId, sessionOwnership.requireOwnCoachProfile(coachProfileId)));
    }

    /** US-03c — gym accepts or rejects an application. */
    @PatchMapping("/api/applications/{applicationId}/review")
    public ResponseEntity<CoachApplicationResponse> review(
            @PathVariable Long applicationId,
            @Valid @RequestBody ReviewApplicationRequest request) {
        return ResponseEntity.ok(coachApplicationService.review(applicationId, request));
    }

    @GetMapping("/api/positions/{positionId}/applications")
    public ResponseEntity<List<CoachApplicationResponse>> listForPosition(@PathVariable Long positionId) {
        return ResponseEntity.ok(coachApplicationService.listForPosition(positionId));
    }

    @GetMapping("/api/coaches/{coachProfileId}/applications")
    public ResponseEntity<List<CoachApplicationResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(coachApplicationService.listForCoach(coachProfileId));
    }
}
