package com.example.fitlink.nutrition.controller;

import jakarta.validation.Valid;
import com.example.fitlink.nutrition.dto.GroceryDtos.CreateGroceryTemplateRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryTemplateResponse;
import com.example.fitlink.nutrition.service.GroceryTemplateService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/grocery-templates")
@RequiredArgsConstructor
public class GroceryTemplateController {

    private final GroceryTemplateService templateService;

    @GetMapping
    public ResponseEntity<List<GroceryTemplateResponse>> list(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(templateService.listForCoach(coachProfileId));
    }

    @PostMapping
    public ResponseEntity<GroceryTemplateResponse> create(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateGroceryTemplateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(templateService.create(coachProfileId, request));
    }

    @PutMapping("/{templateId}")
    public ResponseEntity<GroceryTemplateResponse> update(
            @PathVariable Long coachProfileId, @PathVariable Long templateId,
            @Valid @RequestBody CreateGroceryTemplateRequest request) {
        return ResponseEntity.ok(templateService.update(coachProfileId, templateId, request));
    }

    @DeleteMapping("/{templateId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long coachProfileId, @PathVariable Long templateId) {
        templateService.delete(coachProfileId, templateId);
        return ResponseEntity.noContent().build();
    }
}
