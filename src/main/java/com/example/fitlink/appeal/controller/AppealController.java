package com.example.fitlink.appeal.controller;

import jakarta.validation.Valid;
import com.example.fitlink.appeal.dto.AppealDtos.*;
import com.example.fitlink.appeal.service.AppealService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class AppealController {

    private final AppealService appealService;

    @PostMapping("/api/users/{userId}/appeals")
    public ResponseEntity<AppealResponse> submit(
            @PathVariable Long userId, @Valid @RequestBody SubmitAppealRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(appealService.submit(userId, request));
    }

    @GetMapping("/api/users/{userId}/appeals/latest")
    public ResponseEntity<AppealResponse> getLatest(@PathVariable Long userId) {
        return appealService.getLatestForUser(userId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/api/admin/appeals")
    public ResponseEntity<List<AppealResponse>> listPending() {
        return ResponseEntity.ok(appealService.listPending());
    }

    @PatchMapping("/api/admin/appeals/{appealId}/respond")
    public ResponseEntity<AppealResponse> respond(
            @PathVariable Long appealId, @Valid @RequestBody RespondAppealRequest request) {
        return ResponseEntity.ok(appealService.respond(appealId, request));
    }
}
