package com.example.fitlink.fitness.controller;

import com.example.fitlink.common.exception.TooManyRequestsException;
import com.example.fitlink.common.util.RateLimiter;
import com.example.fitlink.fitness.service.StravaWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

/**
 * Strava's webhook endpoint (developers.strava.com/docs/webhooks). Public —
 * Strava has no FitLink session — and listed as such in SecurityConfig and
 * RolePolicy. What it may do is in {@link StravaWebhookService}: store an
 * event, which is later checked against Strava itself before anything changes.
 *
 * <p>Register it once, when real access exists (see HANDOFF / the report):
 * callback URL {@code {FITLINK_BACKEND_BASE_URL}/api/fitness/strava/webhook}.
 */
@RestController
@RequestMapping("/api/fitness/strava/webhook")
@RequiredArgsConstructor
public class StravaWebhookController {

    private final StravaWebhookService webhookService;
    private final RateLimiter rateLimiter;

    /** The subscription handshake: echo hub.challenge if hub.verify_token matches. */
    @GetMapping
    public ResponseEntity<Map<String, String>> verify(
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge,
            HttpServletRequest request) {
        limit(request);
        return webhookService.verifySubscription(mode, token, challenge)
                .map(c -> ResponseEntity.ok(Map.of("hub.challenge", c)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.FORBIDDEN).build());
    }

    /** One event. 200 as soon as it is stored; processing happens later. */
    @PostMapping
    public ResponseEntity<Void> receive(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        limit(request);
        webhookService.receive(body);
        return ResponseEntity.ok().build();
    }

    /** Room for Strava's bursts, a ceiling on junk. */
    private void limit(HttpServletRequest request) {
        if (!rateLimiter.tryAcquire("fitness:strava-webhook:" + request.getRemoteAddr(), 120, Duration.ofMinutes(1))) {
            throw new TooManyRequestsException("Too many requests.");
        }
    }
}
