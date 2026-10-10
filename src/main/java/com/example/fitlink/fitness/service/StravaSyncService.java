package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.TooManyRequestsException;
import com.example.fitlink.fitness.dto.FitnessDtos.SyncResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.RunSource;
import com.example.fitlink.fitness.provider.ActivityFitnessProvider.ProviderActivity;
import com.example.fitlink.fitness.provider.ProviderCallException;
import com.example.fitlink.fitness.provider.RunActivityTypes;
import com.example.fitlink.fitness.provider.StravaProvider;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.fitness.repository.RunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Brings a client's Strava runs into FitLink's {@code runs} table.
 *
 * <h2>What it guarantees</h2>
 * <ul>
 *   <li><b>Idempotent.</b> Every write is {@link RunRepository#upsert}, keyed on
 *       (user, STRAVA, activity id): running a sync twice, or a sync and a
 *       webhook for the same activity at once, updates one row.</li>
 *   <li><b>Runs only.</b> {@link RunActivityTypes} decides; a ride is skipped.</li>
 *   <li><b>Honest status.</b> The provider throws instead of returning an
 *       empty list on failure, so a failed pass is recorded FAILED and leaves
 *       the incremental window where it was.</li>
 *   <li><b>No HTTP inside a transaction.</b> The provider is read first; the
 *       writes happen after, in one short transaction.</li>
 * </ul>
 *
 * <h2>Window</h2>
 * The first import (or the first after a reconnect, which starts a fresh
 * connection) reads {@code fitlink.fitness.strava.initial-import-days} back.
 * After a successful pass the next one reads from two days before it, which
 * catches late uploads; edits to older runs arrive by webhook.
 */
@Service
public class StravaSyncService {

    private static final Logger log = LoggerFactory.getLogger(StravaSyncService.class);

    /** Overlap with the previous pass, for runs uploaded after they happened. */
    static final int OVERLAP_DAYS = 2;

    private final FitnessConnectionRepository connectionRepository;
    private final RunRepository runRepository;
    private final FitnessConnectionService connectionService;
    private final ObjectProvider<StravaProvider> stravaProvider;
    private final TransactionTemplate tx;
    private final int initialImportDays;
    private final boolean keepSourceDeleted;

    public StravaSyncService(FitnessConnectionRepository connectionRepository,
                             RunRepository runRepository,
                             FitnessConnectionService connectionService,
                             ObjectProvider<StravaProvider> stravaProvider,
                             PlatformTransactionManager transactionManager,
                             @Value("${fitlink.fitness.strava.initial-import-days:365}") int initialImportDays,
                             @Value("${fitlink.fitness.runs.keep-source-deleted:true}") boolean keepSourceDeleted) {
        this.connectionRepository = connectionRepository;
        this.runRepository = runRepository;
        this.connectionService = connectionService;
        this.stravaProvider = stravaProvider;
        this.tx = new TransactionTemplate(transactionManager);
        this.initialImportDays = Math.max(1, initialImportDays);
        this.keepSourceDeleted = keepSourceDeleted;
    }

    // ── Full / incremental import ─────────────────────────────────────────────

    /**
     * Imports the user's runs now. Throws a user-facing exception when there
     * is nothing to sync with (not connected, needs reconnecting, Strava down
     * or rate-limiting) — the caller decides whether that reaches the user.
     */
    public SyncResponse sync(Long userId) {
        StravaProvider provider = requireProvider();
        FitnessConnection connection = connectionRepository
                .findByUserIdAndProvider(userId, FitnessProviderType.STRAVA)
                .orElseThrow(() -> new ConflictException("Connect Strava to bring in your runs."));

        // Refreshes if needed; throws "please reconnect" if the grant is gone.
        String token = connectionService.freshAccessToken(connection);

        LocalDate since = connection.getLastSyncAt() != null
                && connection.getLastSyncStatus() == FitnessConnection.SyncStatus.OK
                ? connection.getLastSyncAt().toLocalDate().minusDays(OVERLAP_DAYS)
                : LocalDate.now().minusDays(initialImportDays);

        List<ProviderActivity> fetched;
        try {
            fetched = provider.fetchActivities(token, since);
        } catch (ProviderCallException e) {
            recordFailure(connection.getId(), e);
            throw userFacing(e);
        }

        LocalDateTime finished = LocalDateTime.now();
        int written = tx.execute(s -> {
            int n = 0;
            for (ProviderActivity a : fetched) {
                if (ownedBy(a, connection) && store(userId, a)) n++;
            }
            connectionRepository.findById(connection.getId()).ifPresent(c -> {
                c.setLastSyncAt(finished);
                c.setLastSyncStatus(FitnessConnection.SyncStatus.OK);
            });
            return n;
        });
        return new SyncResponse(written, finished);
    }

    /** {@link #sync}, for the OAuth callback: a failed first import must not
     *  turn a successful connect into an error page. It is recorded on the
     *  connection and "Sync now" retries it. */
    public void syncQuietly(Long userId) {
        try {
            sync(userId);
        } catch (RuntimeException e) {
            log.warn("Initial Strava import failed for user {}: {}", userId, e.getClass().getSimpleName());
        }
    }

    // ── One activity (webhooks) ───────────────────────────────────────────────

    /**
     * Applies a create/update/delete event for one activity. The event's own
     * content is never trusted: the activity is re-read from Strava with the
     * owner's token, so a forged event can only cause a re-read. A delete is
     * applied only when Strava confirms the activity is gone (404).
     *
     * @return what was done, for the event log.
     */
    public String applyActivityEvent(FitnessConnection connection, String activityId) {
        StravaProvider provider = requireProvider();
        Long userId = connection.getUser().getId();
        String token = connectionService.freshAccessToken(connection);

        Optional<ProviderActivity> current;
        try {
            current = provider.fetchActivity(token, activityId);
        } catch (ProviderCallException e) {
            if (e.kind() == ProviderCallException.Kind.UNAUTHORIZED) {
                connectionService.markNeedsReauth(connection.getId());
            }
            throw e;
        }

        if (current.isPresent() && !ownedBy(current.get(), connection)) {
            // Not this athlete's activity (a forged event naming someone
            // else's public activity): never planted in their My Runs.
            return "not the athlete's activity";
        }
        if (current.isPresent() && RunActivityTypes.isRun(current.get().type())) {
            tx.executeWithoutResult(s -> store(userId, current.get()));
            return "stored";
        }
        // Gone at Strava, or no longer a run (re-typed to a ride): out of My Runs.
        int removed = tx.execute(s -> removeRun(userId, activityId));
        return removed > 0 ? (keepSourceDeleted ? "hidden" : "deleted") : "nothing to remove";
    }

    // ── Shared ────────────────────────────────────────────────────────────────

    /** Strava names the owner on every activity; one that names another
     *  athlete is refused. An activity with no owner field is accepted. */
    private static boolean ownedBy(ProviderActivity a, FitnessConnection connection) {
        return a.ownerAthleteId() == null || a.ownerAthleteId().equals(connection.getProviderUserId());
    }

    /** Writes one activity if it is a run with a start time. */
    private boolean store(Long userId, ProviderActivity a) {
        if (!RunActivityTypes.isRun(a.type()) || a.startedAt() == null || a.providerActivityId() == null) {
            return false;
        }
        runRepository.upsert(userId, RunSource.STRAVA.name(), a.providerActivityId(),
                truncate(a.name(), 255), truncate(a.type(), 40), a.startedAt(),
                a.distanceMeters(), a.movingTimeSeconds(), a.elapsedTimeSeconds(),
                a.averageSpeedMps(), a.maxSpeedMps(), a.elevationGainMeters(),
                a.averageHeartRate(), a.maxHeartRate(), a.calories(),
                a.startLatitude(), a.startLongitude(), a.endLatitude(), a.endLongitude(),
                a.routePolyline(), a.description());
        return true;
    }

    /**
     * The documented delete behaviour: with keep-source-deleted on (default)
     * the row is kept and hidden from every read, and comes back if Strava
     * ever returns the activity again; off, the row is deleted.
     */
    private int removeRun(Long userId, String activityId) {
        return keepSourceDeleted
                ? runRepository.markSourceDeleted(userId, RunSource.STRAVA.name(), activityId)
                : runRepository.deleteBySourceActivity(userId, RunSource.STRAVA.name(), activityId);
    }

    private void recordFailure(Long connectionId, ProviderCallException e) {
        if (e.kind() == ProviderCallException.Kind.UNAUTHORIZED) {
            connectionService.markNeedsReauth(connectionId);
        }
        tx.executeWithoutResult(s -> connectionRepository.findById(connectionId).ifPresent(c -> {
            c.setLastSyncAt(LocalDateTime.now());
            c.setLastSyncStatus(FitnessConnection.SyncStatus.FAILED);
        }));
    }

    private static RuntimeException userFacing(ProviderCallException e) {
        return switch (e.kind()) {
            case UNAUTHORIZED -> new ConflictException(
                    "Your Strava connection needs to be renewed. Please reconnect it.");
            case RATE_LIMITED -> new TooManyRequestsException(e.getMessage());
            case UNAVAILABLE -> new ConflictException(e.getMessage());
        };
    }

    private StravaProvider requireProvider() {
        StravaProvider provider = stravaProvider.getIfAvailable();
        if (provider == null || !provider.isConfigured()) {
            throw new ConflictException("Strava is not available on this server yet.");
        }
        return provider;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
