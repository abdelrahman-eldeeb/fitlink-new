package com.example.fitlink.nutrition.controller;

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

    /** Client's own food log for that day, created or replaced. */
    @PutMapping("/days/{planDate}/log")
    public ResponseEntity<DietPlanResponse> saveOwnPlan(
            @PathVariable Long clientProfileId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate planDate,
            @RequestBody SaveOwnDietPlanRequest request) {
        return ResponseEntity.ok(dietPlanService.saveOwnPlan(clientProfileId, planDate, request));
    }

    @PatchMapping("/plans/{planId}/complete")
    public ResponseEntity<DietPlanResponse> markCompleted(
            @PathVariable Long clientProfileId, @PathVariable Long planId) {
        return ResponseEntity.ok(dietPlanService.markCompleted(clientProfileId, planId));
    }

    @DeleteMapping("/plans/{planId}")
    public ResponseEntity<Void> deleteOwnPlan(
            @PathVariable Long clientProfileId, @PathVariable Long planId) {
        dietPlanService.deleteOwnPlan(clientProfileId, planId);
        return ResponseEntity.noContent().build();
    }

    /** Copy an unused day onto a free future one — what keeps UNUSED from
     *  meaning the plan is lost. */
    @PostMapping("/plans/{planId}/reuse")
    public ResponseEntity<DietPlanResponse> reuse(
            @PathVariable Long clientProfileId, @PathVariable Long planId,
            @RequestBody ReuseDietPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dietPlanService.reuse(clientProfileId, planId, request));
    }

    @GetMapping("/requests")
    public ResponseEntity<List<DietPlanRequestResponse>> listRequests(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(dietPlanService.listRequests(clientProfileId));
    }

    @PostMapping("/requests")
    public ResponseEntity<DietPlanRequestResponse> requestCoachPlan(
            @PathVariable Long clientProfileId,
            @RequestBody CreateDietPlanRequestRequest request) {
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
