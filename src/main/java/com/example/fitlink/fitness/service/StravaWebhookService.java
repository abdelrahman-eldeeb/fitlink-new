package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.scheduling.SchedulerLock;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.FitnessWebhookEvent;
import com.example.fitlink.fitness.provider.ProviderCallException;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.fitness.repository.FitnessWebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Strava's push events (developers.strava.com/docs/webhooks), isolated from
 * the rest of FitLink: nothing else depends on them, and with no subscription
 * registered at Strava none ever arrive.
 *
 * <h2>Receive, then process</h2>
 * Strava wants a 200 within two seconds and retries otherwise, while handling
 * an event can mean a token refresh plus an API call. So {@link #receive}
 * only validates and stores; {@link #processPending} (every 20 s, one
 * instance) does the work, and retries a Strava outage up to five times.
 *
 * <h2>Trust</h2>
 * Strava does not sign its events. What stands in for a signature:
 * <ul>
 *   <li>the subscription id must match {@code STRAVA_WEBHOOK_SUBSCRIPTION_ID}
 *       when one is configured;</li>
 *   <li>the athlete must be connected here, or the event is ignored;</li>
 *   <li>content is never taken from the event — the activity is re-read from
 *       Strava with the athlete's own token, and a delete is applied only when
 *       Strava answers 404. A forged event can therefore cause a re-read and
 *       nothing else.</li>
 * </ul>
 * The one event acted on without a re-read is an athlete deauthorisation,
 * and it is confirmed differently: the stored token must stop working.
 *
 * <h2>Events</h2>
 * activity create/update → stored (or updated) if it is a run; activity
 * delete → hidden (or deleted, by configuration) once Strava confirms;
 * athlete update with {@code authorized=false} → the connection is removed,
 * runs stay (or go, by configuration).
 */
@Service
public class StravaWebhookService {

    private static final Logger log = LoggerFactory.getLogger(StravaWebhookService.class);

    static final int MAX_ATTEMPTS = 5;
    static final int MAX_PENDING_PER_ATHLETE = 100;
    static final int RETENTION_DAYS = 30;
    private static final int BATCH = 50;
    private static final Pattern NUMERIC = Pattern.compile("^[0-9]{1,20}$");
    private static final Set<String> OBJECT_TYPES = Set.of("activity", "athlete");
    private static final Set<String> ASPECTS = Set.of("create", "update", "delete");

    private final FitnessWebhookEventRepository eventRepository;
    private final FitnessConnectionRepository connectionRepository;
    private final FitnessConnectionService connectionService;
    private final StravaSyncService syncService;
    private final SchedulerLock schedulerLock;
    private final String verifyToken;
    private final String subscriptionId;

    public StravaWebhookService(FitnessWebhookEventRepository eventRepository,
                                FitnessConnectionRepository connectionRepository,
                                FitnessConnectionService connectionService,
                                StravaSyncService syncService,
                                SchedulerLock schedulerLock,
                                @Value("${fitlink.fitness.strava.webhook-verify-token:}") String verifyToken,
                                @Value("${fitlink.fitness.strava.webhook-subscription-id:}") String subscriptionId) {
        this.eventRepository = eventRepository;
        this.connectionRepository = connectionRepository;
        this.connectionService = connectionService;
        this.syncService = syncService;
        this.schedulerLock = schedulerLock;
        this.verifyToken = verifyToken;
        this.subscriptionId = subscriptionId;
    }

    /**
     * The subscription handshake: Strava sends hub.mode=subscribe, our verify
     * token, and a challenge to echo. Refused when no verify token is set —
     * an empty one would match an empty guess.
     *
     * @return the challenge to echo, or empty to refuse.
     */
    public Optional<String> verifySubscription(String mode, String token, String challenge) {
        if (verifyToken == null || verifyToken.isBlank()) return Optional.empty();
        if (!"subscribe".equals(mode) || token == null || challenge == null || challenge.length() > 200) {
            return Optional.empty();
        }
        boolean match = MessageDigest.isEqual(
                verifyToken.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
        return match ? Optional.of(challenge) : Optional.empty();
    }

    /** Validates and stores one event. Malformed → 400; foreign subscription → ignored. */
    public void receive(Map<String, Object> body) {
        String objectType = str(body.get("object_type"));
        String aspect = str(body.get("aspect_type"));
        String objectId = str(body.get("object_id"));
        String ownerId = str(body.get("owner_id"));
        if (!OBJECT_TYPES.contains(objectType) || !ASPECTS.contains(aspect)
                || objectId == null || !NUMERIC.matcher(objectId).matches()
                || ownerId == null || !NUMERIC.matcher(ownerId).matches()) {
            throw new BadRequestException("Malformed Strava event.");
        }
        if (subscriptionId != null && !subscriptionId.isBlank()
                && !subscriptionId.equals(str(body.get("subscription_id")))) {
            log.warn("Strava event for an unknown subscription ignored");
            return;
        }
        // Only athletes connected here: anything else is stored nowhere, so
        // a flood of made-up owners cannot grow the table (review F3).
        if (connectionRepository.findByProviderAndProviderUserId(FitnessProviderType.STRAVA, ownerId).isEmpty()) {
            return;
        }
        // A ceiling per athlete, so one connected account cannot be used to
        // queue unbounded Strava reads against the app's shared quota.
        if (eventRepository.countPendingFor(FitnessProviderType.STRAVA, ownerId) >= MAX_PENDING_PER_ATHLETE) {
            log.warn("Strava events for one athlete over the pending ceiling; dropping");
            return;
        }
        String updates = body.get("updates") instanceof Map<?, ?> u ? u.toString() : null;
        if (updates != null && updates.length() > 1000) updates = updates.substring(0, 1000);
        LocalDateTime eventTime = null;
        if (body.get("event_time") instanceof Number n) {
            try {
                eventTime = LocalDateTime.ofInstant(Instant.ofEpochSecond(n.longValue()), ZoneId.systemDefault());
            } catch (java.time.DateTimeException outOfRange) {
                throw new BadRequestException("Malformed Strava event.");
            }
        }
        // Duplicates (Strava retries a slow 200) are dropped by the unique key.
        eventRepository.insertIfNew(FitnessProviderType.STRAVA.name(), objectType, objectId, aspect,
                ownerId, updates, eventTime);
    }

    /** Settled events are kept 30 days, as a log; then deleted daily. */
    @Scheduled(cron = "0 40 3 * * *")
    public void purgeSettled() {
        schedulerLock.runExclusively("strava-webhook-purge",
                () -> eventRepository.deleteSettledBefore(LocalDateTime.now().minusDays(RETENTION_DAYS)));
    }

    @Scheduled(fixedDelay = 20_000)
    public void processPendingOnSchedule() {
        schedulerLock.runExclusively("strava-webhook-events", this::processPending);
    }

    /** Works through the stored events, oldest first. Returns how many it settled. */
    public int processPending() {
        List<FitnessWebhookEvent> batch = eventRepository.findPending(FitnessProviderType.STRAVA, PageRequest.of(0, BATCH));
        int settled = 0;
        for (FitnessWebhookEvent e : batch) {
            if (process(e)) settled++;
        }
        return settled;
    }

    private boolean process(FitnessWebhookEvent e) {
        e.setAttempts(e.getAttempts() + 1);
        try {
            Optional<FitnessConnection> connection = connectionRepository
                    .findByProviderAndProviderUserId(FitnessProviderType.STRAVA, e.getOwnerId());
            if (connection.isEmpty()) {
                finish(e, FitnessWebhookEvent.Status.IGNORED, "athlete not connected");
            } else if ("athlete".equals(e.getObjectType())) {
                handleAthlete(e, connection.get());
            } else {
                String outcome = syncService.applyActivityEvent(connection.get(), e.getObjectId());
                finish(e, FitnessWebhookEvent.Status.DONE, outcome);
            }
            return true;
        } catch (ProviderCallException ex) {
            if (ex.kind() == ProviderCallException.Kind.UNAUTHORIZED || e.getAttempts() >= MAX_ATTEMPTS) {
                finish(e, FitnessWebhookEvent.Status.FAILED, ex.kind().name());
                return true;
            }
            e.setLastError(ex.kind().name());
            eventRepository.save(e);   // stays PENDING; retried next pass
            return false;
        } catch (RuntimeException ex) {
            // Needs reauth, provider gone, or a bug: not worth retrying blindly.
            log.warn("Strava event {} failed: {}", e.getId(), ex.getClass().getSimpleName());
            finish(e, FitnessWebhookEvent.Status.FAILED, ex.getClass().getSimpleName());
            return true;
        }
    }

    /**
     * Strava sends {@code updates: {authorized: "false"}} when the athlete
     * withdraws access. Events are unsigned, so this is acted on only with
     * proof: the stored refresh token must be REFUSED by Strava (400/401).
     * An outage or rate limit proves nothing and is retried; a connection
     * already waiting for a reconnect is left as it is (security review
     * 2026-10-07, F2).
     */
    private void handleAthlete(FitnessWebhookEvent e, FitnessConnection connection) {
        boolean deauthorized = e.getUpdates() != null && e.getUpdates().contains("authorized=false");
        if (!deauthorized) {
            finish(e, FitnessWebhookEvent.Status.IGNORED, "athlete update");
            return;
        }
        if (Boolean.TRUE.equals(connection.getNeedsReauth())) {
            finish(e, FitnessWebhookEvent.Status.IGNORED, "already needs reconnecting");
            return;
        }
        try {
            connection.setTokenExpiresAt(LocalDateTime.now().minusMinutes(1));   // force a refresh
            connectionService.freshAccessToken(connection);
            finish(e, FitnessWebhookEvent.Status.IGNORED, "deauthorization not confirmed");
            return;
        } catch (RuntimeException refusedOrDown) {
            boolean refused = connectionRepository.findById(connection.getId())
                    .map(c -> Boolean.TRUE.equals(c.getNeedsReauth())).orElse(false);
            if (!refused) {
                // Strava unreachable: no proof either way. Retry later.
                throw new ProviderCallException(ProviderCallException.Kind.UNAVAILABLE, "refresh not answered");
            }
        }
        connectionService.revokedAtProvider(connection.getUser().getId(), FitnessProviderType.STRAVA);
        finish(e, FitnessWebhookEvent.Status.DONE, "connection removed");
    }

    private void finish(FitnessWebhookEvent e, FitnessWebhookEvent.Status status, String note) {
        e.setStatus(status);
        e.setProcessedAt(LocalDateTime.now());
        e.setLastError(note == null || note.length() <= 255 ? note : note.substring(0, 255));
        eventRepository.save(e);
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
