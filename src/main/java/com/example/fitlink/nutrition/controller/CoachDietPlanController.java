package com.example.fitlink.nutrition.controller;

import jakarta.validation.Valid;
import com.example.fitlink.nutrition.dto.NutritionDtos.DeclineDietPlanRequestRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.SaveCoachDietPlanRequest;
import com.example.fitlink.nutrition.service.CoachDietPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/diet")
@RequiredArgsConstructor
public class CoachDietPlanController {

    private final CoachDietPlanService dietPlanService;

    @GetMapping("/requests")
    public ResponseEntity<List<DietPlanRequestResponse>> listRequests(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false, defaultValue = "false") boolean pendingOnly) {
        return ResponseEntity.ok(dietPlanService.listRequests(coachProfileId, pendingOnly));
    }

    /** Everything this coach has written, or just one client's when filtered. */
    @GetMapping("/plans")
    public ResponseEntity<List<DietPlanResponse>> listPlans(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false) Long clientProfileId) {
        return ResponseEntity.ok(dietPlanService.listPlans(coachProfileId, clientProfileId));
    }

    /** Write or rewrite one client-day. Fulfils that day's open request, if any. */
    @PutMapping("/plans")
    public ResponseEntity<DietPlanResponse> savePlan(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody SaveCoachDietPlanRequest request) {
        return ResponseEntity.ok(dietPlanService.savePlan(coachProfileId, request));
    }

    @PatchMapping("/requests/{requestId}/decline")
    public ResponseEntity<DietPlanRequestResponse> decline(
            @PathVariable Long coachProfileId, @PathVariable Long requestId,
            @Valid @RequestBody DeclineDietPlanRequestRequest request) {
        return ResponseEntity.ok(dietPlanService.decline(coachProfileId, requestId, request));
    }
}
