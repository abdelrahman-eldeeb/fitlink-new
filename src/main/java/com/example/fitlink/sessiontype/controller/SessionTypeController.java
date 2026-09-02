package com.example.fitlink.sessiontype.controller;

import jakarta.validation.Valid;
import com.example.fitlink.sessiontype.dto.SessionTypeDtos.*;
import com.example.fitlink.sessiontype.service.SessionTypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SessionTypeController {

    private final SessionTypeService sessionTypeService;

    @GetMapping("/api/session-types")
    public ResponseEntity<List<SessionTypeResponse>> list(@RequestParam(required = false) String category) {
        return ResponseEntity.ok(sessionTypeService.listByCategory(category));
    }

    @PostMapping("/api/admin/session-types")
    public ResponseEntity<SessionTypeResponse> create(@Valid @RequestBody CreateSessionTypeRequest req) {
        return ResponseEntity.ok(sessionTypeService.create(req));
    }

    @GetMapping("/api/coaches/{coachProfileId}/pricing")
    public ResponseEntity<List<PricingResponse>> getCoachPricing(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(sessionTypeService.getCoachPricing(coachProfileId));
    }

    @PutMapping("/api/coaches/{coachProfileId}/pricing")
    public ResponseEntity<List<PricingResponse>> setCoachPricing(
            @PathVariable Long coachProfileId, @Valid @RequestBody SetPricingRequest req) {
        return ResponseEntity.ok(sessionTypeService.setCoachPricing(coachProfileId, req));
    }

    @GetMapping("/api/gyms/{gymId}/pricing")
    public ResponseEntity<List<PricingResponse>> getGymPricing(@PathVariable Long gymId) {
        return ResponseEntity.ok(sessionTypeService.getGymPricing(gymId));
    }

    @PutMapping("/api/gyms/{gymId}/pricing")
    public ResponseEntity<List<PricingResponse>> setGymPricing(
            @PathVariable Long gymId, @Valid @RequestBody SetPricingRequest req) {
        return ResponseEntity.ok(sessionTypeService.setGymPricing(gymId, req));
    }
}
