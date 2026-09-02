package com.example.fitlink.nutrition.controller;

import jakarta.validation.Valid;
import com.example.fitlink.nutrition.dto.NutritionDtos.CreateDietTemplateRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietTemplateResponse;
import com.example.fitlink.nutrition.service.DietTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/diet-templates")
@RequiredArgsConstructor
public class DietTemplateController {

    private final DietTemplateService templateService;

    @GetMapping
    public ResponseEntity<List<DietTemplateResponse>> list(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(templateService.listForCoach(coachProfileId));
    }

    @PostMapping
    public ResponseEntity<DietTemplateResponse> create(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateDietTemplateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(templateService.create(coachProfileId, request));
    }

    @PutMapping("/{templateId}")
    public ResponseEntity<DietTemplateResponse> update(
            @PathVariable Long coachProfileId, @PathVariable Long templateId,
            @Valid @RequestBody CreateDietTemplateRequest request) {
        return ResponseEntity.ok(templateService.update(coachProfileId, templateId, request));
    }

    @DeleteMapping("/{templateId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long coachProfileId, @PathVariable Long templateId) {
        templateService.delete(coachProfileId, templateId);
        return ResponseEntity.noContent().build();
    }
}
