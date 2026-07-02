package com.example.fitlink.gym.controller;

import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;
import com.example.fitlink.gym.dto.GymDtos.UpdateGymRequest;
import com.example.fitlink.gym.service.GymService;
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

    /** US-01c */
    @PostMapping("/register")
    public ResponseEntity<GymResponse> registerGym(@RequestBody RegisterGymRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gymService.registerGym(request));
    }

    @GetMapping("/{gymId}")
    public ResponseEntity<GymResponse> getGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymService.getGym(gymId));
    }

    /** US-02 — gym manager edits their own profile. */
    @PatchMapping("/{gymId}")
    public ResponseEntity<GymResponse> updateGym(@PathVariable Long gymId, @RequestBody UpdateGymRequest request) {
        return ResponseEntity.ok(gymService.updateGym(gymId, request));
    }

    @PatchMapping("/{gymId}/acknowledge-rejection")
    public ResponseEntity<GymResponse> acknowledgeRejection(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymService.acknowledgeRejection(gymId));
    }

    /** Resolves a logged-in gym manager's own gymId from their userId. */
    @GetMapping("/by-manager/{managerId}")
    public ResponseEntity<GymResponse> getByManagerId(@PathVariable Long managerId) {
        return ResponseEntity.ok(gymService.getByManagerId(managerId));
    }

    /** US-03a */
    @GetMapping("/search")
    public ResponseEntity<List<GymResponse>> searchByCity(@RequestParam String city) {
        return ResponseEntity.ok(gymService.searchByCity(city));
    }
}
