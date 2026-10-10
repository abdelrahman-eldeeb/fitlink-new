package com.example.fitlink.fitness.controller;

import com.example.fitlink.common.exception.TooManyRequestsException;
import com.example.fitlink.common.util.RateLimiter;
import com.example.fitlink.fitness.service.WhoopWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

/**
 * WHOOP's webhook endpoint (phase_cg). Public — WHOOP has no FitLink session —
 * and listed as such in SecurityConfig and RolePolicy; every delivery must
 * carry WHOOP's signature ({@link WhoopWebhookService}).
 *
 * <p>Register it in the WHOOP developer dashboard once there is a public
 * HTTPS backend: {@code {FITLINK_BACKEND_BASE_URL}/api/fitness/whoop/webhook},
 * model version v2.
 */
@RestController
@RequestMapping("/api/fitness/whoop/webhook")
@RequiredArgsConstructor
public class WhoopWebhookController {

    private final WhoopWebhookService webhookService;
    private final RateLimiter rateLimiter;

    /** The raw bytes, because the signature is over the body exactly as sent. */
    @PostMapping
    public ResponseEntity<Void> receive(@RequestBody(required = false) byte[] body,
                                        @RequestHeader(name = "X-WHOOP-Signature", required = false) String signature,
                                        @RequestHeader(name = "X-WHOOP-Signature-Timestamp", required = false) String timestamp,
                                        HttpServletRequest request) {
        // Only refused deliveries count against the source: behind a proxy
        // every caller may share one address, and unsigned junk must not use
        // up the budget WHOOP's genuine deliveries need (review, F5). A
        // genuine delivery is bounded by the per-member ceiling instead.
        String bucket = "fitness:whoop-webhook-refused:" + request.getRemoteAddr();
        if (rateLimiter.isLimited(bucket, 120, Duration.ofMinutes(1))) {
            throw new TooManyRequestsException("Too many requests.");
        }
        return switch (webhookService.receive(timestamp, signature, body)) {
            case REFUSED -> {
                rateLimiter.tryAcquire(bucket, 120, Duration.ofMinutes(1));
                yield ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
            case UNAVAILABLE -> ResponseEntity.notFound().build();
            case STORED, IGNORED -> ResponseEntity.noContent().build();
        };
    }
}
