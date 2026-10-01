package com.example.fitlink.gym.controller;

import com.example.fitlink.gym.dto.GymTourDtos.*;
import com.example.fitlink.gym.service.GymTourService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Admin → 360° Tours. Admin-only by route (SecurityConfig and RolePolicy both
 * pin /api/admin/**). Every write answers with the whole tour so the editor
 * redraws from one response.
 */
@RestController
@RequestMapping("/api/admin/gyms/{gymId}/tour")
@RequiredArgsConstructor
public class AdminGymTourController {

    private final GymTourService tourService;

    @GetMapping
    public ResponseEntity<GymTourResponse> get(@PathVariable Long gymId) {
        return ResponseEntity.ok(tourService.forAdmin(gymId));
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(@PathVariable Long gymId) {
        tourService.deleteTour(gymId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/publish")
    public ResponseEntity<GymTourResponse> publish(@PathVariable Long gymId) {
        return ResponseEntity.ok(tourService.publish(gymId));
    }

    @PostMapping("/unpublish")
    public ResponseEntity<GymTourResponse> unpublish(@PathVariable Long gymId) {
        return ResponseEntity.ok(tourService.unpublish(gymId));
    }

    @PutMapping("/start")
    public ResponseEntity<GymTourResponse> setStart(@PathVariable Long gymId,
                                                    @Valid @RequestBody SetStartAreaRequest request) {
        return ResponseEntity.ok(tourService.setStartArea(gymId, request.areaId()));
    }

    @PostMapping("/areas")
    public ResponseEntity<GymTourResponse> addArea(@PathVariable Long gymId,
                                                   @Valid @RequestBody CreateTourAreaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tourService.addArea(gymId, request));
    }

    @PatchMapping("/areas/{areaId}")
    public ResponseEntity<GymTourResponse> updateArea(@PathVariable Long gymId, @PathVariable Long areaId,
                                                      @Valid @RequestBody UpdateTourAreaRequest request) {
        return ResponseEntity.ok(tourService.updateArea(gymId, areaId, request));
    }

    @DeleteMapping("/areas/{areaId}")
    public ResponseEntity<GymTourResponse> deleteArea(@PathVariable Long gymId, @PathVariable Long areaId) {
        return ResponseEntity.ok(tourService.deleteArea(gymId, areaId));
    }

    @PostMapping("/areas/{areaId}/links")
    public ResponseEntity<GymTourResponse> addLink(@PathVariable Long gymId, @PathVariable Long areaId,
                                                   @Valid @RequestBody SaveTourLinkRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tourService.addLink(gymId, areaId, request));
    }

    @PutMapping("/areas/{areaId}/links/{linkId}")
    public ResponseEntity<GymTourResponse> updateLink(@PathVariable Long gymId, @PathVariable Long areaId,
                                                      @PathVariable Long linkId,
                                                      @Valid @RequestBody SaveTourLinkRequest request) {
        return ResponseEntity.ok(tourService.updateLink(gymId, areaId, linkId, request));
    }

    @DeleteMapping("/areas/{areaId}/links/{linkId}")
    public ResponseEntity<GymTourResponse> deleteLink(@PathVariable Long gymId, @PathVariable Long areaId,
                                                      @PathVariable Long linkId) {
        return ResponseEntity.ok(tourService.deleteLink(gymId, areaId, linkId));
    }
}
