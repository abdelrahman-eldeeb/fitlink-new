package com.example.fitlink.gym.controller;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.gym.dto.GymTourDtos.GymTourResponse;
import com.example.fitlink.gym.service.GymTourService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** A gym's 360° tour as visitors see it: published only, except to admin and
 *  the gym's own manager (GymTourService). Writing is admin's —
 *  {@link AdminGymTourController}. */
@RestController
@RequestMapping("/api/gyms/{gymId}/tour")
@RequiredArgsConstructor
public class GymTourController {

    private final GymTourService tourService;

    @GetMapping
    public ResponseEntity<GymTourResponse> get(@PathVariable Long gymId,
                                               @AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(tourService.forViewer(gymId, me));
    }
}
