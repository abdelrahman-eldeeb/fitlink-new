package com.example.fitlink.pkg.controller;

import jakarta.validation.Valid;
import com.example.fitlink.pkg.dto.PackageDtos.PackageCancellationDecisionRequest;
import com.example.fitlink.pkg.dto.PackageDtos.PackageCancellationDecisionResponse;
import com.example.fitlink.pkg.service.PackageCancellationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-16b. */
@RestController
@RequiredArgsConstructor
public class PackageCancellationController {

    private final PackageCancellationService packageCancellationService;

    @GetMapping("/api/coaches/{coachProfileId}/package-cancellations/pending")
    public ResponseEntity<List<PackageCancellationDecisionResponse>> listPending(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(packageCancellationService.listPendingForCoach(coachProfileId));
    }

    @PatchMapping("/api/package-cancellations/{decisionId}/decide")
    public ResponseEntity<PackageCancellationDecisionResponse> decide(
            @PathVariable Long decisionId,
            @Valid @RequestBody PackageCancellationDecisionRequest request) {
        return ResponseEntity.ok(packageCancellationService.decide(decisionId, request.decision()));
    }
}
