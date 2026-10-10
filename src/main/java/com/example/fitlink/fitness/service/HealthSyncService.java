package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.TooManyRequestsException;
import com.example.fitlink.common.scheduling.SchedulerLock;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.provider.HealthFitnessProvider;
import com.example.fitlink.fitness.provider.ProviderCallException;
import com.example.fitlink.fitness.provider.ProviderHealth;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.fitness.repository.HealthDayRepository;
import com.example.fitlink.fitness.repository.HealthWorkoutRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Brings a client's health data from their provider (WHOOP) into FitLink's
 * {@code health_days} / {@code health_workouts} (phase_cg). The counterpart of
 * {@link StravaSyncService}, with the same guarantees:
 * <ul>
 *   <li><b>Idempotent:</b> every write is an upsert keyed on the provider's
 *       ids; a sync, a scheduled pass and a webhook at once update one row.</li>
 *   <li><b>Honest status:</b> a provider failure is recorded (FAILED + why)
 *       and leaves the incremental window where it was. Stored data stays and
 *       keeps showing.</li>
 *   <li><b>No HTTP inside a transaction:</b> read first, write after.</li>
 *   <li><b>Screens never wait on WHOOP:</b> nothing renders from here.</li>
 * </ul>
 *
 * <h2>When it runs</h2>
 * On connect (first import, {@code fitlink.fitness.whoop.initial-import-days}
 * back), on the client's "Refresh" (rate-limited), on a WHOOP webhook, and on
 * a schedule for every live connection not synced recently. Each later pass
 * reads from {@value #OVERLAP_DAYS} days before the last good one, because
 * WHOOP rescores a day after its sleep is processed.
 */
@Service
public class HealthSyncService {

    private static final Logger log = LoggerFactory.getLogger(HealthSyncService.class);

    static final int OVERLAP_DAYS = 3;
    /** A started sync older than this is treated as finished (crashed). */
    static final int SYNCING_FOR_AT_MOST_MINUTES = 2;

    private final FitnessConnectionRepository connectionRepository;
    private final HealthDayRepository dayRepository;
    private final HealthWorkoutRepository workoutRepository;
    private final FitnessConnectionService connectionService;
    private final SchedulerLock schedulerLock;
    private final TransactionTemplate tx;
    private final Map<FitnessProviderType, HealthFitnessProvider> providers = new EnumMap<>(FitnessProviderType.class);
    private final int initialImportDays;
    private final int scheduledEveryHours;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    public HealthSyncService(FitnessConnectionRepository connectionRepository,
                             HealthDayRepository dayRepository,
                             HealthWorkoutRepository workoutRepository,
                             FitnessConnectionService connectionService,
                             SchedulerLock schedulerLock,
                             PlatformTransactionManager transactionManager,
                             List<HealthFitnessProvider> providerBeans,
                             @Value("${fitlink.fitness.whoop.initial-import-days:30}") int initialImportDays,
                             @Value("${fitlink.fitness.whoop.sync-every-hours:3}") int scheduledEveryHours) {
        this.connectionRepository = connectionRepository;
        this.dayRepository = dayRepository;
        this.workoutRepository = workoutRepository;
        this.connectionService = connectionService;
        this.schedulerLock = schedulerLock;
        this.tx = new TransactionTemplate(transactionManager);
        providerBeans.forEach(p -> providers.put(p.getType(), p));
        this.initialImportDays = Math.max(1, initialImportDays);
        this.scheduledEveryHours = Math.max(1, scheduledEveryHours);
    }

    public record SyncResult(int days, int workouts, LocalDateTime syncedAt) {}

    /** Whether this server has a provider for it (real or DEV_ONLY mock). */
    public Optional<HealthFitnessProvider> provider(FitnessProviderType type) {
        HealthFitnessProvider p = providers.get(type);
        return p != null && p.isConfigured() ? Optional.of(p) : Optional.empty();
    }

    /**
     * Imports the user's WHOOP data now. Throws a user-facing exception when
     * there is nothing to sync with (not connected, needs reconnecting, WHOOP
     * down or rate-limiting); the caller decides whether that reaches anyone.
     */
    public SyncResult sync(Long userId) {
        HealthFitnessProvider provider = provider(FitnessProviderType.WHOOP)
                .orElseThrow(() -> new ConflictException("WHOOP is not available on this server yet."));
        FitnessConnection connection = connectionRepository
                .findByUserIdAndProvider(userId, FitnessProviderType.WHOOP)
                .orElseThrow(() -> new ConflictException("Connect WHOOP to see your health data in FitLink."));

        markStarted(connection.getId());
        try {
            String token;
            try {
                // Refreshes if needed; throws "please reconnect" if the grant is gone.
                token = connectionService.freshAccessToken(connection);
            } catch (ConflictException e) {
                boolean refused = connectionRepository.findById(connection.getId())
                        .map(c -> Boolean.TRUE.equals(c.getNeedsReauth())).orElse(true);
                if (!refused) recordFailure(connection.getId(), ProviderCallException.Kind.UNAVAILABLE);
                throw e;
            }

            LocalDateTime since = connection.getLastSyncAt() != null
                    && connection.getLastSyncStatus() == FitnessConnection.SyncStatus.OK
                    ? connection.getLastSyncAt().minusDays(OVERLAP_DAYS)
                    : LocalDateTime.now().minusDays(initialImportDays);

            ProviderHealth.Batch batch;
            try {
                batch = provider.fetchHealth(token, since);
            } catch (ProviderCallException e) {
                if (e.kind() == ProviderCallException.Kind.UNAUTHORIZED) {
                    connectionService.markNeedsReauth(connection.getId());
                }
                recordFailure(connection.getId(), e.kind());
                throw userFacing(e);
            }

            LocalDateTime finished = LocalDateTime.now();
            LocalDateTime connectedAt = connection.getConnectedAt();
            int[] written = tx.execute(s -> {
                // Still the same grant? Locked, so a Disconnect either waits for
                // this write and then deletes it, or has already won and nothing
                // is written — the data never outlives the grant (security
                // review 2026-10-08, F1). A reconnect in between is a new grant.
                if (!stillConnected(connection.getId(), connectedAt)) return new int[]{0, 0};
                int[] n = store(userId, provider.getType().name(), batch);
                connectionRepository.findById(connection.getId()).ifPresent(c -> {
                    c.setLastSyncAt(finished);
                    c.setLastSyncStatus(FitnessConnection.SyncStatus.OK);
                    c.setLastSyncError(null);
                });
                return n;
            });
            return new SyncResult(written[0], written[1], finished);
        } finally {
            markFinished(connection.getId());
        }
    }

    /** {@link #sync} where a failure must not reach anyone (connect, schedule,
     *  webhooks). It is recorded on the connection either way. */
    public void syncQuietly(Long userId) {
        try {
            sync(userId);
        } catch (RuntimeException e) {
            log.warn("Health sync failed for user {}: {}", userId, e.getClass().getSimpleName());
        }
    }

    /** Every live WHOOP connection not synced in the last interval, one at a time. */
    @Scheduled(cron = "0 15 * * * *")
    public void syncOnSchedule() {
        schedulerLock.runExclusively("health-sync", this::syncDue);
    }

    /** @return how many connections it synced. */
    public int syncDue() {
        if (provider(FitnessProviderType.WHOOP).isEmpty()) return 0;
        LocalDateTime due = LocalDateTime.now().minusHours(scheduledEveryHours);
        int n = 0;
        for (FitnessConnection c : connectionRepository.findByProviderAndNeedsReauthFalse(FitnessProviderType.WHOOP)) {
            if (c.getLastSyncAt() == null || c.getLastSyncAt().isBefore(due)) {
                syncQuietly(c.getUser().getId());
                n++;
            }
        }
        return n;
    }

    /**
     * A record WHOOP reports deleted (webhook). Its {@code id} is a sleep (for
     * sleep and recovery: WHOOP deletes a recovery with its sleep) or a workout.
     * @return how many rows changed.
     */
    public int applyDeleted(Long userId, String objectType, String objectId) {
        String provider = FitnessProviderType.WHOOP.name();
        return tx.execute(s -> switch (objectType) {
            case "sleep", "recovery" -> dayRepository.clearSleep(userId, provider, objectId);
            case "workout" -> workoutRepository.deleteBySource(userId, provider, objectId);
            default -> 0;
        });
    }

    // ── Storing ──────────────────────────────────────────────────────────────

    /**
     * Days first (recovery and sleep attach to a stored day), then recoveries,
     * then the main sleep of each day — the one the recovery names, else the
     * latest-ending non-nap sleep of that cycle. Naps are not stored.
     *
     * @return {days written, workouts written}
     */
    private int[] store(Long userId, String provider, ProviderHealth.Batch b) {
        int days = 0;
        for (ProviderHealth.Cycle c : b.cycles()) {
            if (c.cycleId() == null || c.start() == null) continue;
            days += dayRepository.upsertCycle(userId, provider, c.cycleId(), c.start(), c.end(),
                    c.strain(), c.averageHeartRate(), c.maxHeartRate(), c.kilojoules());
        }

        Map<String, String> sleepOfCycle = new HashMap<>();
        for (ProviderHealth.Recovery r : b.recoveries()) {
            if (r.cycleId() == null) continue;
            if (r.sleepId() != null) sleepOfCycle.put(r.cycleId(), r.sleepId());
            dayRepository.applyRecovery(userId, provider, r.cycleId(), r.sleepId(), r.recoveryScore(),
                    r.hrvRmssdMs(), r.restingHeartRate(), r.spo2Percent(), r.skinTempCelsius());
        }

        Map<String, ProviderHealth.Sleep> mainSleep = new HashMap<>();
        for (ProviderHealth.Sleep sl : b.sleeps()) {
            if (sl.nap() || sl.cycleId() == null || sl.sleepId() == null) continue;
            String named = sleepOfCycle.get(sl.cycleId());
            ProviderHealth.Sleep current = mainSleep.get(sl.cycleId());
            boolean isNamed = sl.sleepId().equals(named);
            boolean currentNamed = current != null && current.sleepId().equals(named);
            if (current == null || (isNamed && !currentNamed)
                    || (!currentNamed && endsLater(sl, current))) {
                mainSleep.put(sl.cycleId(), sl);
            }
        }
        for (ProviderHealth.Sleep sl : mainSleep.values()) {
            dayRepository.applySleep(userId, provider, sl.cycleId(), sl.sleepId(), sl.start(), sl.end(),
                    sl.sleepDurationMs(), sl.timeInBedMs(), sl.performancePercent(), sl.efficiencyPercent(),
                    sl.respiratoryRate());
        }

        int workouts = 0;
        for (ProviderHealth.Workout w : b.workouts()) {
            if (w.workoutId() == null || w.start() == null) continue;
            workouts += workoutRepository.upsert(userId, provider, w.workoutId(), truncate(w.sportName(), 60),
                    w.start(), w.end(), w.strain(), w.averageHeartRate(), w.maxHeartRate(), w.kilojoules(),
                    w.distanceMeters());
        }
        return new int[]{days, workouts};
    }

    private boolean stillConnected(Long connectionId, LocalDateTime connectedAt) {
        Optional<FitnessConnection> live = connectionRepository.findById(connectionId);
        if (live.isEmpty()) return false;
        try {
            entityManager.refresh(live.get(), jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        } catch (jakarta.persistence.EntityNotFoundException gone) {
            return false;
        }
        return Objects.equals(live.get().getConnectedAt(), connectedAt);
    }

    private static boolean endsLater(ProviderHealth.Sleep a, ProviderHealth.Sleep b) {
        return a.end() != null && (b.end() == null || a.end().isAfter(b.end()));
    }

    // ── Bookkeeping ──────────────────────────────────────────────────────────

    private void markStarted(Long connectionId) {
        tx.executeWithoutResult(s -> connectionRepository.findById(connectionId)
                .ifPresent(c -> c.setSyncStartedAt(LocalDateTime.now())));
    }

    private void markFinished(Long connectionId) {
        tx.executeWithoutResult(s -> connectionRepository.findById(connectionId)
                .ifPresent(c -> c.setSyncStartedAt(null)));
    }

    private void recordFailure(Long connectionId, ProviderCallException.Kind kind) {
        tx.executeWithoutResult(s -> connectionRepository.findById(connectionId).ifPresent(c -> {
            c.setLastSyncAt(LocalDateTime.now());
            c.setLastSyncStatus(FitnessConnection.SyncStatus.FAILED);
            c.setLastSyncError(kind.name());
        }));
    }

    private static RuntimeException userFacing(ProviderCallException e) {
        return switch (e.kind()) {
            case UNAUTHORIZED -> new ConflictException(
                    "Your WHOOP connection needs to be renewed. Please reconnect it.");
            case RATE_LIMITED -> new TooManyRequestsException(e.getMessage());
            case UNAVAILABLE -> new ConflictException(e.getMessage());
        };
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
