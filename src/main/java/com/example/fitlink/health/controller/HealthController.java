package com.example.fitlink.health.controller;

import jakarta.validation.Valid;
import com.example.fitlink.health.dto.HealthDtos.*;
import com.example.fitlink.health.service.HealthMetricService;
import com.example.fitlink.health.service.HealthNoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clients/{clientProfileId}/health")
@RequiredArgsConstructor
public class HealthController {

    private final HealthMetricService healthMetricService;
    private final HealthNoteService healthNoteService;

    /** US-09a — full InBody-style scan. */
    @PostMapping("/metrics")
    public ResponseEntity<HealthMetricResponse> logMetric(
            @PathVariable Long clientProfileId,
            @Valid @RequestBody LogHealthMetricRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(healthMetricService.logMetric(clientProfileId, request));
    }

    /** US-09b — chart-ready time series. */
    @GetMapping("/metrics")
    public ResponseEntity<List<HealthMetricResponse>> getProgressSeries(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(healthMetricService.getProgressSeries(clientProfileId));
    }

    /** US-09a — noteType is INJURY or MEDICAL. */
    @PostMapping("/notes")
    public ResponseEntity<HealthNoteResponse> addNote(
            @PathVariable Long clientProfileId,
            @Valid @RequestBody AddHealthNoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(healthNoteService.addNote(clientProfileId, request));
    }

    @GetMapping("/notes")
    public ResponseEntity<List<HealthNoteResponse>> listNotes(@PathVariable Long clientProfileId) {
        return ResponseEntity.ok(healthNoteService.listForClient(clientProfileId));
    }
}
