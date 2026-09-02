package com.example.fitlink.gym.controller;

import jakarta.validation.Valid;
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
            @Valid @RequestBody CreateGymPositionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gymPositionService.createPosition(gymId, request));
    }

    @GetMapping("/api/gyms/{gymId}/positions")
    public ResponseEntity<List<GymPositionResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymPositionService.listForGym(gymId));
    }

    /** US-03b — coach searches open positions by gym city and/or specialty,
     *  e.g. GET /api/positions/open?city=Alexandria&specialtyId=2. Both
     *  optional - omit either or both to browse everything, same pattern
     *  as CoachController.search(). */
    @GetMapping("/api/positions/open")
    public ResponseEntity<List<GymPositionResponse>> searchOpenPositions(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Long specialtyId,
            @RequestParam(required = false) java.math.BigDecimal minGymRating) {
        return ResponseEntity.ok(
                gymPositionService.searchOpenPositions(city, specialtyId, minGymRating));
    }

    @PatchMapping("/api/positions/{positionId}/close")
    public ResponseEntity<Void> closePosition(@PathVariable Long positionId) {
        gymPositionService.closePosition(positionId);
        return ResponseEntity.noContent().build();
    }
}
