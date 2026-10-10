package com.example.fitlink.fitness.controller;

import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.fitness.provider.ActivityFitnessProvider.ProviderActivity;
import com.example.fitlink.fitness.provider.MockStravaProvider;
import com.example.fitlink.fitness.service.StravaWebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Development only: change the caller's mock Strava data and deliver the
 * webhook Strava would send, so My Runs' create / update / delete / revoke
 * handling can be tried without a Strava account. Exists only when
 * {@link MockStravaProvider} does (never in production).
 *
 * <p>Each action goes through the real webhook path — {@code receive}, then
 * {@code processPending} — so what it proves is the production path, not a
 * shortcut. Every action is on the caller's own mock athlete.
 */
@RestController
@RequestMapping("/api/fitness/strava/mock")
@RequiredArgsConstructor
@ConditionalOnExpression("'${fitlink.fitness.strava.enabled:false}' != 'true' "
        + "and '${fitlink.fitness.strava.mock-enabled:false}' == 'true'")
public class MockStravaController {

    private final MockStravaProvider mock;
    private final StravaWebhookService webhookService;
    private final SessionOwnership sessionOwnership;

    /** The caller's mock athlete's activities as "Strava" holds them now. */
    @GetMapping("/activities")
    public List<ProviderActivity> activities() {
        return mock.listAll(athlete());
    }

    /** A run recorded just now → CREATE event. */
    @PostMapping("/activities")
    public Map<String, Object> create() {
        ProviderActivity run = mock.addRun(athlete());
        return deliver("activity", "create", run.providerActivityId(), null);
    }

    /** The run renamed and its distance corrected → UPDATE event. */
    @PatchMapping("/activities/{activityId}")
    public Map<String, Object> update(@PathVariable String activityId) {
        mock.updateRun(athlete(), activityId)
                .orElseThrow(() -> new ResourceNotFoundException("No such mock activity"));
        return deliver("activity", "update", activityId, Map.of("title", "edited"));
    }

    /** The run deleted on "Strava" → DELETE event. */
    @DeleteMapping("/activities/{activityId}")
    public Map<String, Object> delete(@PathVariable String activityId) {
        if (!mock.deleteRun(athlete(), activityId)) throw new ResourceNotFoundException("No such mock activity");
        return deliver("activity", "delete", activityId, null);
    }

    /** The athlete withdraws FitLink's access on "strava.com" → deauthorization event. */
    @PostMapping("/revoke")
    public Map<String, Object> revoke() {
        String athlete = athlete();
        mock.revokeAthlete(athlete);
        return deliver("athlete", "update", athlete, Map.of("authorized", "false"));
    }

    private String athlete() {
        return mock.athleteIdForUser(sessionOwnership.requireOwnUserId(null));
    }

    private Map<String, Object> deliver(String objectType, String aspect, String objectId,
                                        Map<String, String> updates) {
        Map<String, Object> event = new HashMap<>();
        event.put("object_type", objectType);
        event.put("aspect_type", aspect);
        event.put("object_id", Long.parseLong(objectId));
        event.put("owner_id", Long.parseLong(athlete()));
        event.put("event_time", Instant.now().getEpochSecond());
        if (updates != null) event.put("updates", updates);
        webhookService.receive(event);
        int processed = webhookService.processPending();
        return Map.of("event", event, "processed", processed);
    }
}
