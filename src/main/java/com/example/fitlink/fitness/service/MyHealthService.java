package com.example.fitlink.fitness.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.web.OwnershipGuard;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.fitness.dto.HealthDtos.CoachHealthResponse;
import com.example.fitlink.fitness.dto.HealthDtos.HealthDaySummary;
import com.example.fitlink.fitness.dto.HealthDtos.HealthSnapshot;
import com.example.fitlink.fitness.dto.HealthDtos.LastWorkout;
import com.example.fitlink.fitness.dto.HealthDtos.MyHealthResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.HealthDay;
import com.example.fitlink.fitness.model.HealthWorkout;
import com.example.fitlink.fitness.provider.DevOnlyProvider;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.fitness.repository.HealthDayRepository;
import com.example.fitlink.fitness.repository.HealthWorkoutRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * My Health as people see it (phase_cg) — read from FitLink's stored copy,
 * never from WHOOP, so it loads with WHOOP disconnected, revoked or down.
 *
 * <h2>Who sees what</h2>
 * <ul>
 *   <li><b>The client:</b> their own, always — status, sharing switch, latest
 *       snapshot, the last seven days.</li>
 *   <li><b>A coach:</b> the snapshot only, only while the connection is
 *       healthy (nothing while it needs reconnecting), and only when BOTH hold:
 *       {@link OwnershipGuard#mayReadSharedHealth} (a session still ahead or a
 *       live package with them — checked again here, not only in the guard)
 *       and the client's own "share with my coaches" switch is on (off by
 *       default). "Not connected" and "not shared" look the same to them.</li>
 *   <li><b>Nobody else.</b> Not a gym, not another client, and not an admin:
 *       admins see a connection's health in their own tools, never the
 *       numbers (owner, 2026-09-26). Each of those gets 404.</li>
 * </ul>
 * Every number shown is what the provider measured. There is no
 * interpretation layer; if one is added it belongs beside this class, reading
 * {@link HealthSnapshot}, never inside it.
 */
@Service
@RequiredArgsConstructor
public class MyHealthService {

    private static final Logger log = LoggerFactory.getLogger(MyHealthService.class);

    static final int RECENT_DAYS = 7;
    /** Data older than this is shown as not recent. */
    static final Duration STALE_AFTER = Duration.ofHours(48);
    /** Nothing measured within this → NO_DATA (no snapshot). */
    static final Duration NO_DATA_AFTER = Duration.ofDays(30);

    private final FitnessConnectionRepository connectionRepository;
    private final HealthDayRepository dayRepository;
    private final HealthWorkoutRepository workoutRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final HealthSyncService syncService;
    private final OwnershipGuard ownershipGuard;

    // ── The client ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public MyHealthResponse forClient(Long userId) {
        FitnessProviderType type = FitnessProviderType.WHOOP;
        boolean available = syncService.provider(type).isPresent();
        boolean mock = syncService.provider(type).filter(p -> p instanceof DevOnlyProvider).isPresent();
        Optional<FitnessConnection> found = connectionRepository.findByUserIdAndProvider(userId, type);
        if (found.isEmpty()) {
            return new MyHealthResponse(type.name(), "NOT_CONNECTED", available, mock, false,
                    null, null, null, null, List.of());
        }
        FitnessConnection c = found.get();
        List<HealthDay> days = dayRepository.findLatest(userId, PageRequest.of(0, RECENT_DAYS));
        HealthSnapshot snapshot = snapshot(type, days, latestWorkout(userId));
        return new MyHealthResponse(type.name(), status(c, snapshot), available, mock,
                Boolean.TRUE.equals(c.getShareWithCoaches()), c.getConnectedAt(), c.getLastSyncAt(),
                c.getLastSyncStatus() == FitnessConnection.SyncStatus.FAILED ? c.getLastSyncError() : null,
                snapshot,
                days.stream().map(d -> new HealthDaySummary(d.getCycleStart(), d.getRecoveryScore(),
                        d.getHrvRmssdMs(), d.getRestingHeartRate(), d.getSleepDurationMs(),
                        d.getSleepPerformancePercent(), d.getDayStrain())).toList());
    }

    /** The client's switch. Only while connected: there is nothing to share otherwise. */
    @Transactional
    public void setSharing(Long userId, Boolean share) {
        if (share == null) throw new BadRequestException("shareWithCoaches is required.");
        FitnessConnection c = connectionRepository.findByUserIdAndProvider(userId, FitnessProviderType.WHOOP)
                .orElseThrow(() -> new ConflictException("Connect WHOOP first."));
        c.setShareWithCoaches(share);
        log.info("User {} turned My Health sharing {}", userId, share ? "on" : "off");
    }

    // ── A coach ──────────────────────────────────────────────────────────────

    /**
     * A client's My Health for the coach looking at them. The relationship is
     * checked here as well as in OwnershipGuard, so a call that reaches this
     * method some other way is refused the same.
     */
    @Transactional(readOnly = true)
    public CoachHealthResponse forCoach(AuthenticatedUser me, Long clientProfileId) {
        Long clientUserId = permittedClientUserId(me, clientProfileId);
        FitnessProviderType type = FitnessProviderType.WHOOP;
        // While the grant is broken (expired, or withdrawn in the WHOOP app)
        // coaches see nothing: a client who revoked at WHOOP means "stop"
        // (security review 2026-10-08, F3). The client still sees their own.
        Optional<FitnessConnection> c = connectionRepository.findByUserIdAndProvider(clientUserId, type)
                .filter(conn -> Boolean.TRUE.equals(conn.getShareWithCoaches()))
                .filter(conn -> !Boolean.TRUE.equals(conn.getNeedsReauth()));
        if (c.isEmpty()) return new CoachHealthResponse("NOT_AVAILABLE", null, null, null);
        HealthSnapshot snapshot = snapshot(type,
                dayRepository.findLatest(clientUserId, PageRequest.of(0, RECENT_DAYS)), latestWorkout(clientUserId));
        return new CoachHealthResponse(snapshot == null ? "NO_DATA" : "AVAILABLE", type.name(),
                c.get().getLastSyncAt(), snapshot);
    }

    /**
     * The concise pre-session summary an upcoming-session screen will show:
     * the same rule and the same numbers as {@link #forCoach}, or empty.
     */
    @Transactional(readOnly = true)
    public Optional<HealthSnapshot> preSessionSnapshot(AuthenticatedUser coach, Long clientProfileId) {
        return Optional.ofNullable(forCoach(coach, clientProfileId).snapshot());
    }

    private Long permittedClientUserId(AuthenticatedUser me, Long clientProfileId) {
        if (me == null || me.role() != UserRole.COACH || clientProfileId == null
                || !ownershipGuard.mayReadSharedHealth(me, clientProfileId)) {
            throw notFound();
        }
        return clientProfileRepository.findById(clientProfileId)
                .map(ClientProfile::getUser)
                .filter(u -> u.getRole() == UserRole.CLIENT)
                .map(u -> u.getId())
                .orElseThrow(this::notFound);
    }

    private ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Not found");
    }

    // ── Shared ───────────────────────────────────────────────────────────────

    private String status(FitnessConnection c, HealthSnapshot snapshot) {
        if (Boolean.TRUE.equals(c.getNeedsReauth())) {
            return c.getReauthReason() == FitnessConnection.ReauthReason.REVOKED ? "REVOKED" : "TOKEN_EXPIRED";
        }
        if (c.getSyncStartedAt() != null && c.getSyncStartedAt()
                .isAfter(LocalDateTime.now().minusMinutes(HealthSyncService.SYNCING_FOR_AT_MOST_MINUTES))) {
            return "SYNCING";
        }
        if (c.getLastSyncStatus() == null) return "CONNECTED";
        if (c.getLastSyncStatus() == FitnessConnection.SyncStatus.FAILED) return "API_ERROR";
        return snapshot == null ? "NO_DATA" : "SYNCED";
    }

    private HealthWorkout latestWorkout(Long userId) {
        return workoutRepository.findLatest(userId, PageRequest.of(0, 1)).stream().findFirst().orElse(null);
    }

    /**
     * The newest value of each measure from the newest days (newest first).
     * Strain from the newest day (it may still be going); recovery from the
     * newest day that has one; sleep likewise. Null when nothing was measured
     * within {@link #NO_DATA_AFTER}.
     */
    HealthSnapshot snapshot(FitnessProviderType provider, List<HealthDay> days, HealthWorkout workout) {
        LocalDateTime cutoff = LocalDateTime.now().minus(NO_DATA_AFTER);
        HealthDay strainDay = days.stream().filter(d -> d.getDayStrain() != null).findFirst().orElse(null);
        HealthDay recoveryDay = days.stream().filter(d -> d.getRecoveryScore() != null).findFirst().orElse(null);
        HealthDay sleepDay = days.stream().filter(d -> d.getSleepDurationMs() != null
                || d.getSleepPerformancePercent() != null).findFirst().orElse(null);
        LastWorkout last = workout == null ? null : new LastWorkout(workout.getSportName(), workout.getStartedAt(),
                workout.getEndedAt() == null ? null
                        : (int) Duration.between(workout.getStartedAt(), workout.getEndedAt()).getSeconds(),
                workout.getStrain(), workout.getDistanceMeters());

        LocalDateTime newest = Stream.of(
                        strainDay == null ? null : strainDay.getCycleStart(),
                        recoveryDay == null ? null : recoveryDay.getCycleStart(),
                        sleepDay == null ? null : Objects.requireNonNullElse(sleepDay.getSleepEnd(), sleepDay.getCycleStart()),
                        workout == null ? null : Objects.requireNonNullElse(workout.getEndedAt(), workout.getStartedAt()))
                .filter(Objects::nonNull).max(LocalDateTime::compareTo).orElse(null);
        if (newest == null || newest.isBefore(cutoff)) return null;

        return new HealthSnapshot(provider.name(),
                recoveryDay == null ? null : recoveryDay.getRecoveryScore(),
                recoveryDay == null ? null : recoveryDay.getHrvRmssdMs(),
                recoveryDay == null ? null : recoveryDay.getRestingHeartRate(),
                recoveryDay == null ? null : recoveryDay.getCycleStart(),
                sleepDay == null ? null : sleepDay.getSleepDurationMs(),
                sleepDay == null ? null : sleepDay.getSleepPerformancePercent(),
                sleepDay == null ? null : sleepDay.getSleepEnd(),
                strainDay == null ? null : strainDay.getDayStrain(),
                strainDay == null ? null : strainDay.getCycleStart(),
                strainDay != null && strainDay.getCycleEnd() == null,
                last, newest, newest.isBefore(LocalDateTime.now().minus(STALE_AFTER)));
    }
}
