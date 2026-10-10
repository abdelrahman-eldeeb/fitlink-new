package com.example.fitlink.fitness.controller;

import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.common.exception.TooManyRequestsException;
import com.example.fitlink.common.util.RateLimiter;
import com.example.fitlink.fitness.dto.HealthDtos.CoachHealthResponse;
import com.example.fitlink.fitness.dto.HealthDtos.MyHealthResponse;
import com.example.fitlink.fitness.dto.HealthDtos.SharingRequest;
import com.example.fitlink.fitness.service.HealthSyncService;
import com.example.fitlink.fitness.service.MyHealthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

/**
 * My Health (phase_cg). Connecting, the OAuth callback and disconnecting are
 * the shared {@code FitnessConnectionController} routes with provider
 * {@code whoop}; WHOOP's push events arrive at {@code WhoopWebhookController}.
 *
 * <ul>
 *   <li>{@code /api/fitness/health…} — the signed-in client's own (RolePolicy:
 *       CLIENT; the user is the session's, never a parameter).</li>
 *   <li>{@code GET /api/clients/{clientProfileId}/health/wearable} — a coach
 *       reading a client (RolePolicy: COACH; OwnershipGuard:
 *       {@code mayReadSharedHealth}; then {@code MyHealthService} re-checks
 *       that and the client's sharing switch).</li>
 * </ul>
 * Health responses are never cached by a browser or a proxy.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MyHealthController {

    private final MyHealthService healthService;
    private final HealthSyncService syncService;
    private final SessionOwnership sessionOwnership;
    private final RateLimiter rateLimiter;

    @GetMapping("/fitness/health")
    public ResponseEntity<MyHealthResponse> mine() {
        return noStore(healthService.forClient(sessionOwnership.requireOwnUserId(null)));
    }

    /** The client's "share My Health with my coaches" switch. */
    @PutMapping("/fitness/health/sharing")
    public ResponseEntity<MyHealthResponse> sharing(@RequestBody SharingRequest body) {
        Long userId = sessionOwnership.requireOwnUserId(null);
        healthService.setSharing(userId, body == null ? null : body.shareWithCoaches());
        return noStore(healthService.forClient(userId));
    }

    /**
     * "Refresh" in My Health: imports from WHOOP now. Rate-limited — each pass
     * reads four WHOOP collections against the app's shared quota, and the
     * schedule and webhooks keep data current without anyone pressing it.
     */
    @PostMapping("/fitness/whoop/sync")
    public ResponseEntity<MyHealthResponse> sync() {
        Long userId = sessionOwnership.requireOwnUserId(null);
        if (!rateLimiter.tryAcquire("fitness:whoop-sync:" + userId, 6, Duration.ofMinutes(15))) {
            throw new TooManyRequestsException("Too many attempts. Please wait a moment and try again.");
        }
        syncService.sync(userId);
        return noStore(healthService.forClient(userId));
    }

    /** A client's My Health, for their coach. */
    @GetMapping("/clients/{clientProfileId}/health/wearable")
    public ResponseEntity<CoachHealthResponse> forCoach(@PathVariable Long clientProfileId) {
        return noStore(healthService.forCoach(sessionOwnership.current(), clientProfileId));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
