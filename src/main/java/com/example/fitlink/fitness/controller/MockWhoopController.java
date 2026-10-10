package com.example.fitlink.fitness.controller;

import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.fitness.provider.MockWhoopProvider;
import com.example.fitlink.fitness.provider.ProviderCallException;
import com.example.fitlink.fitness.provider.WhoopMapper;
import com.example.fitlink.fitness.service.WhoopWebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * DEV_ONLY: drive the caller's mock WHOOP member, so every My Health state
 * can be seen without a WHOOP account. Exists only when
 * {@link MockWhoopProvider} does — never in production.
 *
 * <p>Webhook simulations are signed and go through the real
 * {@code WhoopWebhookService} path ({@code receive}, then
 * {@code processPending}), so they exercise production code, not a shortcut.
 * Every action is on the caller's own mock member.
 */
@RestController
@RequestMapping("/api/fitness/whoop/mock")
@RequiredArgsConstructor
@ConditionalOnExpression("'${fitlink.fitness.whoop.enabled:false}' != 'true' "
        + "and '${fitlink.fitness.whoop.mock-enabled:false}' == 'true'")
public class MockWhoopController {

    private final MockWhoopProvider mock;
    private final WhoopWebhookService webhookService;
    private final SessionOwnership sessionOwnership;

    /** WHOOP access withdrawn in the WHOOP app → the next sync gets 401 (REVOKED). */
    @PostMapping("/revoke")
    public Map<String, Object> revoke() {
        mock.revokeMember(member());
        return Map.of("ok", true);
    }

    /** The refresh token stops working → the next refresh is refused (TOKEN_EXPIRED). */
    @PostMapping("/expire")
    public Map<String, Object> expire() {
        mock.expireGrant(member());
        return Map.of("ok", true);
    }

    /** The next sync fails as an outage (or {@code ?kind=RATE_LIMITED}) → API_ERROR. */
    @PostMapping("/fail")
    public Map<String, Object> fail(@RequestParam(defaultValue = "UNAVAILABLE") String kind) {
        mock.failNext(ProviderCallException.Kind.valueOf(kind.equals("RATE_LIMITED") ? "RATE_LIMITED" : "UNAVAILABLE"));
        return Map.of("ok", true);
    }

    /** The member has (or no longer has) no data → NO_DATA after a sync. */
    @PostMapping("/empty")
    public Map<String, Object> empty(@RequestParam(defaultValue = "true") boolean on) {
        mock.setEmpty(member(), on);
        return Map.of("ok", true);
    }

    /** A workout recorded now, then WHOOP's signed workout.updated webhook. */
    @PostMapping("/workouts")
    public Map<String, Object> addWorkout() {
        String id = mock.addWorkout(member());
        return deliver("workout.updated", id);
    }

    /** The workout deleted at "WHOOP", then the signed workout.deleted webhook. */
    @DeleteMapping("/workouts/{workoutId}")
    public Map<String, Object> deleteWorkout(@PathVariable String workoutId) {
        mock.deleteWorkout(workoutId);
        return deliver("workout.deleted", workoutId);
    }

    private String member() {
        return mock.memberIdForUser(sessionOwnership.requireOwnUserId(null));
    }

    private Map<String, Object> deliver(String type, String objectId) {
        String body = "{\"user_id\":" + member() + ",\"id\":\"" + objectId + "\",\"type\":\"" + type
                + "\",\"trace_id\":\"" + UUID.randomUUID() + "\"}";
        byte[] raw = body.getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(System.currentTimeMillis());
        WhoopWebhookService.Outcome outcome = webhookService.receive(ts,
                WhoopMapper.sign(MockWhoopProvider.MOCK_WEBHOOK_SECRET, ts, raw), raw);
        return Map.of("outcome", outcome.name(), "processed", webhookService.processPending(), "id", objectId);
    }
}
