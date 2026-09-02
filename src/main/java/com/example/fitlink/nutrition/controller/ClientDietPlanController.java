package com.example.fitlink.nutrition.controller;

import jakarta.validation.Valid;
import com.example.fitlink.nutrition.dto.NutritionDtos.CreateDietPlanRequestRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietDayResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.ReuseDietPlanRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.SaveOwnDietPlanRequest;
import com.example.fitlink.nutrition.service.ClientDietPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/clients/{clientProfileId}/diet")
@RequiredArgsConstructor
public class ClientDietPlanController {

    private final ClientDietPlanService dietPlanService;

    /** Every day the client has a plan for. The screen splits these into
     *  upcoming / completed / unused on the bucket field. */
    @GetMapping("/plans")
    public ResponseEntity<List<DietPlanResponse>> listPlans(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(dietPlanService.listPlans(clientProfileId));
    }

    /** One chosen day — the date-first flow's read. */
    @GetMapping("/days/{planDate}")
    public ResponseEntity<DietDayResponse> getDay(
            @PathVariable Long clientProfileId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate planDate) {
        return ResponseEntity.ok(dietPlanService.getDay(clientProfileId, planDate));
    }

    /* Clients no longer author their own nutrition.
     *
     * saveOwnPlan / deleteOwnPlan / reuse used to let a client write a food
     * log for any day their coach hadn't claimed, producing DietPlanSource
     * .CLIENT rows. That is gone by product decision: a diet plan is now
     * something a packaged, nutrition-approved coach prescribes, and the
     * client's side of it is following the plan (markCompleted) and asking for
     * one (the /requests endpoints below).
     *
     * Reading, completing and requesting all remain. Only authoring left.
     */

    @PatchMapping("/plans/{planId}/complete")
    public ResponseEntity<DietPlanResponse> markCompleted(
            @PathVariable Long clientProfileId, @PathVariable Long planId) {
        return ResponseEntity.ok(dietPlanService.markCompleted(clientProfileId, planId));
    }

    @GetMapping("/requests")
    public ResponseEntity<List<DietPlanRequestResponse>> listRequests(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(dietPlanService.listRequests(clientProfileId));
    }

    @PostMapping("/requests")
    public ResponseEntity<DietPlanRequestResponse> requestCoachPlan(
            @PathVariable Long clientProfileId,
            @Valid @RequestBody CreateDietPlanRequestRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dietPlanService.requestCoachPlan(clientProfileId, request));
    }

    @DeleteMapping("/requests/{requestId}")
    public ResponseEntity<Void> cancelRequest(
            @PathVariable Long clientProfileId, @PathVariable Long requestId) {
        dietPlanService.cancelRequest(clientProfileId, requestId);
        return ResponseEntity.noContent().build();
    }
}
