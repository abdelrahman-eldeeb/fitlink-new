package com.example.fitlink.appeal.controller;

import com.example.fitlink.appeal.dto.AppealDtos.*;
import com.example.fitlink.appeal.service.AppealService;
import com.example.fitlink.auth.model.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Suspension appeals (owner decision 2026-09-20).
 *
 * <p>The account side is about the caller only — no id in the path — because
 * it is reached from a suspended session, whose allowlist
 * (SuspendedAccountAccess) names exact paths. It replaces
 * {@code /api/users/{userId}/appeals}, which no suspended account could reach.
 * The admin side stays under /api/admin, which SecurityConfig holds to ADMIN.
 */
@RestController
@RequiredArgsConstructor
public class AppealController {

    private final AppealService appealService;

    @PostMapping("/api/auth/suspension-appeals")
    public ResponseEntity<AppealResponse> submit(@AuthenticationPrincipal AuthenticatedUser me,
                                                 @Valid @RequestBody SubmitAppealRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(appealService.submit(me.userId(), request));
    }

    /** Every appeal this account has sent, newest first — the latest one's status and reply lead. */
    @GetMapping("/api/auth/suspension-appeals")
    public ResponseEntity<List<AppealResponse>> mine(@AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok(appealService.listForUser(me.userId()));
    }

    @GetMapping("/api/admin/appeals")
    public ResponseEntity<List<AdminAppealResponse>> listPending() {
        return ResponseEntity.ok(appealService.listPending());
    }

    @PatchMapping("/api/admin/appeals/{appealId}/respond")
    public ResponseEntity<AppealResponse> respond(
            @PathVariable Long appealId, @Valid @RequestBody RespondAppealRequest request) {
        return ResponseEntity.ok(appealService.respond(appealId, request));
    }
}
