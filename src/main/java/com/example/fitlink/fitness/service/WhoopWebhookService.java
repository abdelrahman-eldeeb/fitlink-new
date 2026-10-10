package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.scheduling.SchedulerLock;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.FitnessWebhookEvent;
import com.example.fitlink.fitness.provider.HealthFitnessProvider;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.fitness.repository.FitnessWebhookEventRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * WHOOP's push events (developer.whoop.com/docs/developing/webhooks, model
 * v2), phase_cg. With no webhook URL registered at WHOOP none arrive, and My
 * Health still updates on its schedule and on "Refresh".
 *
 * <h2>Trust</h2>
 * WHOOP signs every delivery: {@code X-WHOOP-Signature} =
 * base64(HMAC-SHA256(client secret, {@code X-WHOOP-Signature-Timestamp} + raw
 * body)). An unsigned, mis-signed or stale delivery (timestamp more than
 * {@link #MAX_SKEW} away — a replay) is refused before anything is stored.
 * Even a genuine event changes nothing by its content: an update triggers a
 * re-read from WHOOP with the member's own token; only a delete is applied
 * as stated, and only to that member's own rows.
 *
 * <h2>Receive, then process</h2>
 * WHOOP wants a 2xx within about a second and retries five times over an
 * hour. So {@link #receive} only verifies and stores (one row per
 * {@code trace_id}, so retries are stored once); {@link #processPending},
 * every 20 s on one instance, does the work — one re-sync per member per
 * pass however many of their events are waiting.
 *
 * <h2>Events</h2>
 * {@code recovery|sleep|workout.updated} → re-sync the member;
 * {@code sleep.deleted} / {@code recovery.deleted} (the {@code id} is the
 * sleep's, in v2) → the sleep and its recovery are cleared from that day;
 * {@code workout.deleted} → that workout is deleted.
 */
@Service
public class WhoopWebhookService {

    private static final Logger log = LoggerFactory.getLogger(WhoopWebhookService.class);

    static final Duration MAX_SKEW = Duration.ofMinutes(5);
    static final int MAX_PENDING_PER_MEMBER = 100;
    static final int MAX_ATTEMPTS = 5;
    private static final int BATCH = 50;
    private static final int MAX_BODY = 4096;
    private static final Pattern NUMERIC = Pattern.compile("^[0-9]{1,20}$");
    private static final Pattern OBJECT_ID = Pattern.compile("^[A-Za-z0-9-]{1,64}$");
    private static final Set<String> TYPES = Set.of("recovery", "sleep", "workout");
    private static final Set<String> ASPECTS = Set.of("updated", "deleted");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final FitnessWebhookEventRepository eventRepository;
    private final FitnessConnectionRepository connectionRepository;
    private final HealthSyncService syncService;
    private final SchedulerLock schedulerLock;

    public WhoopWebhookService(FitnessWebhookEventRepository eventRepository,
                               FitnessConnectionRepository connectionRepository,
                               HealthSyncService syncService,
                               SchedulerLock schedulerLock) {
        this.eventRepository = eventRepository;
        this.connectionRepository = connectionRepository;
        this.syncService = syncService;
        this.schedulerLock = schedulerLock;
    }

    public enum Outcome { STORED, IGNORED, REFUSED, UNAVAILABLE }

    /**
     * Verifies and stores one delivery.
     *
     * @return REFUSED (bad signature or stale — answer 401), UNAVAILABLE (no
     *         WHOOP on this server — 404), IGNORED (not a connected member,
     *         a duplicate, or over the ceiling — still 2xx, so WHOOP stops
     *         retrying) or STORED.
     * @throws BadRequestException a signed body that is not a WHOOP event.
     */
    public Outcome receive(String timestamp, String signature, byte[] rawBody) {
        Optional<HealthFitnessProvider> provider = syncService.provider(FitnessProviderType.WHOOP);
        if (provider.isEmpty()) return Outcome.UNAVAILABLE;
        if (rawBody == null || rawBody.length == 0 || rawBody.length > MAX_BODY) return Outcome.REFUSED;
        if (!fresh(timestamp) || !provider.get().verifyWebhookSignature(timestamp, rawBody, signature)) {
            log.warn("WHOOP webhook refused: bad signature or timestamp");
            return Outcome.REFUSED;
        }

        JsonNode body;
        try {
            body = JSON.readTree(rawBody);
        } catch (Exception e) {
            throw new BadRequestException("Malformed WHOOP event.");
        }
        String userId = text(body, "user_id");
        String objectId = text(body, "id");
        String type = text(body, "type");
        String traceId = text(body, "trace_id");
        String[] parts = type == null ? new String[0] : type.split("\\.", 2);
        if (userId == null || !NUMERIC.matcher(userId).matches()
                || objectId == null || !OBJECT_ID.matcher(objectId).matches()
                || parts.length != 2 || !TYPES.contains(parts[0]) || !ASPECTS.contains(parts[1])
                || traceId == null || traceId.isBlank() || traceId.length() > 100) {
            throw new BadRequestException("Malformed WHOOP event.");
        }
        if (connectionRepository.findByProviderAndProviderUserId(FitnessProviderType.WHOOP, userId).isEmpty()) {
            return Outcome.IGNORED;
        }
        if (eventRepository.countPendingFor(FitnessProviderType.WHOOP, userId) >= MAX_PENDING_PER_MEMBER) {
            log.warn("WHOOP events for one member over the pending ceiling; dropping");
            return Outcome.IGNORED;
        }
        int inserted = eventRepository.insertTracedIfNew(FitnessProviderType.WHOOP.name(), parts[0], objectId,
                parts[1], userId, traceId);
        return inserted > 0 ? Outcome.STORED : Outcome.IGNORED;
    }

    @Scheduled(fixedDelay = 20_000)
    public void processPendingOnSchedule() {
        schedulerLock.runExclusively("whoop-webhook-events", this::processPending);
    }

    /** Works through the stored events, oldest first. Returns how many it settled. */
    public int processPending() {
        List<FitnessWebhookEvent> batch = eventRepository.findPending(FitnessProviderType.WHOOP, PageRequest.of(0, BATCH));
        Set<String> resynced = new HashSet<>();
        int settled = 0;
        for (FitnessWebhookEvent e : batch) {
            e.setAttempts(e.getAttempts() + 1);
            try {
                Optional<FitnessConnection> connection = connectionRepository
                        .findByProviderAndProviderUserId(FitnessProviderType.WHOOP, e.getOwnerId());
                if (connection.isEmpty()) {
                    finish(e, FitnessWebhookEvent.Status.IGNORED, "member not connected");
                } else if ("deleted".equals(e.getAspectType())) {
                    int n = syncService.applyDeleted(connection.get().getUser().getId(), e.getObjectType(), e.getObjectId());
                    finish(e, FitnessWebhookEvent.Status.DONE, n > 0 ? "removed" : "nothing to remove");
                } else if (!resynced.add(e.getOwnerId())) {
                    finish(e, FitnessWebhookEvent.Status.DONE, "covered by this pass's sync");
                } else {
                    syncService.sync(connection.get().getUser().getId());
                    finish(e, FitnessWebhookEvent.Status.DONE, "synced");
                }
                settled++;
            } catch (RuntimeException ex) {
                // WHOOP down, rate-limited, or the member must reconnect. A
                // reconnect will not come from retrying; an outage might.
                boolean needsReauth = connectionRepository
                        .findByProviderAndProviderUserId(FitnessProviderType.WHOOP, e.getOwnerId())
                        .map(c -> Boolean.TRUE.equals(c.getNeedsReauth())).orElse(true);
                if (needsReauth || e.getAttempts() >= MAX_ATTEMPTS) {
                    finish(e, FitnessWebhookEvent.Status.FAILED, ex.getClass().getSimpleName());
                    settled++;
                } else {
                    resynced.remove(e.getOwnerId());
                    e.setLastError(ex.getClass().getSimpleName());
                    eventRepository.save(e);
                }
            }
        }
        return settled;
    }

    /** Within {@link #MAX_SKEW} of now, in milliseconds since the epoch. */
    private static boolean fresh(String timestamp) {
        if (timestamp == null || !NUMERIC.matcher(timestamp).matches()) return false;
        try {
            Instant sent = Instant.ofEpochMilli(Long.parseLong(timestamp));
            return Duration.between(sent, Instant.now()).abs().compareTo(MAX_SKEW) <= 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String text(JsonNode body, String field) {
        JsonNode v = body.get(field);
        return v == null || v.isNull() || v.isContainerNode() ? null : v.asText();
    }

    private void finish(FitnessWebhookEvent e, FitnessWebhookEvent.Status status, String note) {
        e.setStatus(status);
        e.setProcessedAt(java.time.LocalDateTime.now());
        e.setLastError(note == null || note.length() <= 255 ? note : note.substring(0, 255));
        eventRepository.save(e);
    }
}
