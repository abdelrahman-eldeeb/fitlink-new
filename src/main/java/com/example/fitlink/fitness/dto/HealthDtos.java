package com.example.fitlink.fitness.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * What the app is allowed to know about a client's My Health (phase_cg).
 *
 * <p>NOTE WHAT IS ABSENT: tokens, the provider's user id, scopes, raw provider
 * JSON. These types have no field that could carry them, so no mapper change
 * can start returning one.
 */
public final class HealthDtos {
    private HealthDtos() {}

    /**
     * The client's own My Health.
     *
     * @param status NOT_CONNECTED · CONNECTED (no sync finished yet) · SYNCING ·
     *        SYNCED · NO_DATA (synced, nothing recent) · TOKEN_EXPIRED ·
     *        REVOKED · API_ERROR (last sync failed; stored data still shown)
     * @param available false when this server has no WHOOP provider at all
     * @param mock DEV_ONLY data from the development stand-in; never true in
     *        production (ProductionSafetyCheck)
     * @param lastSyncError on API_ERROR: RATE_LIMITED or UNAVAILABLE
     */
    public record MyHealthResponse(
            String provider,
            String status,
            boolean available,
            boolean mock,
            boolean shareWithCoaches,
            LocalDateTime connectedAt,
            LocalDateTime lastSyncedAt,
            String lastSyncError,
            HealthSnapshot snapshot,
            List<HealthDaySummary> recentDays
    ) {}

    /**
     * What a coach sees (only after OwnershipGuard and the sharing switch).
     *
     * @param status AVAILABLE · NO_DATA · NOT_AVAILABLE — the last covers "not
     *        connected" and "not shared" alike, so a coach cannot tell which.
     */
    public record CoachHealthResponse(
            String status,
            String provider,
            LocalDateTime lastSyncedAt,
            HealthSnapshot snapshot
    ) {}

    /**
     * The latest of each measure, in FitLink's terms. Null = not measured or
     * not scored; never a stand-in value. Also what a pre-session summary
     * reads ({@code MyHealthService.preSessionSnapshot}).
     *
     * @param recoveryFor the start of the day the recovery, HRV and resting
     *        heart rate belong to
     * @param sleepEndedAt when the sleep that the sleep figures describe ended
     * @param strainFor the start of the day the strain belongs to (may still be going)
     * @param dataTimestamp the newest moment any of these was measured
     * @param stale true when that is more than two days ago
     */
    public record HealthSnapshot(
            String provider,
            Integer recoveryScore,
            Double hrvRmssdMs,
            Integer restingHeartRate,
            LocalDateTime recoveryFor,
            Long sleepDurationMs,
            Double sleepPerformancePercent,
            LocalDateTime sleepEndedAt,
            Double dayStrain,
            LocalDateTime strainFor,
            boolean strainDayOngoing,
            LastWorkout lastWorkout,
            LocalDateTime dataTimestamp,
            boolean stale
    ) {}

    public record LastWorkout(String sportName, LocalDateTime startedAt, Integer durationSeconds,
                              Double strain, Double distanceMeters) {}

    /** One day of the recent list. */
    public record HealthDaySummary(LocalDateTime dayStart, Integer recoveryScore, Double hrvRmssdMs,
                                   Integer restingHeartRate, Long sleepDurationMs,
                                   Double sleepPerformancePercent, Double dayStrain) {}

    public record SharingRequest(Boolean shareWithCoaches) {}
}
