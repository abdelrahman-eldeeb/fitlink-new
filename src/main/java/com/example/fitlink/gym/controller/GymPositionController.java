package com.example.fitlink.gym.controller;

import com.example.fitlink.gym.dto.GymDtos.CreateGymPositionRequest;
import com.example.fitlink.gym.dto.GymDtos.GymPositionResponse;
import com.example.fitlink.gym.service.GymPositionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class GymPositionController {

    private final GymPositionService gymPositionService;

    /** US-03c — gym posts an open coaching role. */
    @PostMapping("/api/gyms/{gymId}/positions")
    public ResponseEntity<GymPositionResponse> createPosition(
            @PathVariable Long gymId,
            @RequestBody CreateGymPositionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gymPositionService.createPosition(gymId, request));
    }

    @GetMapping("/api/gyms/{gymId}/positions")
    public ResponseEntity<List<GymPositionResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymPositionService.listForGym(gymId));
    }

    /** US-03b — coach browses every currently open position across all gyms. */
    @GetMapping("/api/positions/open")
    public ResponseEntity<List<GymPositionResponse>> listOpenPositions() {
        return ResponseEntity.ok(gymPositionService.listOpenPositions());
    }

    @PatchMapping("/api/positions/{positionId}/close")
    public ResponseEntity<Void> closePosition(@PathVariable Long positionId) {
        gymPositionService.closePosition(positionId);
        return ResponseEntity.noContent().build();
    }
}
