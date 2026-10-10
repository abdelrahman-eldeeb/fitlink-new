package com.example.fitlink.fitness.repository;

import com.example.fitlink.fitness.model.HealthDay;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * My Health's days (phase_cg). Every read is scoped by {@code userId}; there
 * is no read by row id. Writes are keyed on (user, provider, cycle id) so a
 * sync and a webhook for the same day update one row.
 */
public interface HealthDayRepository extends JpaRepository<HealthDay, Long> {

    /** The day itself (strain and heart rate). Recovery and sleep fields are
     *  left as they are: they arrive from other collections. */
    @Modifying
    @Query(value = """
            INSERT INTO health_days (user_id, provider, source_cycle_id, cycle_start, cycle_end,
                day_strain, average_heart_rate, max_heart_rate, kilojoules, created_at, updated_at)
            VALUES (:userId, :provider, :cycleId, :start, :end, :strain, :avgHr, :maxHr, :kj, now(), now())
            ON CONFLICT (user_id, provider, source_cycle_id) DO UPDATE SET
                cycle_start = EXCLUDED.cycle_start,
                cycle_end = EXCLUDED.cycle_end,
                day_strain = EXCLUDED.day_strain,
                average_heart_rate = EXCLUDED.average_heart_rate,
                max_heart_rate = EXCLUDED.max_heart_rate,
                kilojoules = EXCLUDED.kilojoules,
                updated_at = now()
            """, nativeQuery = true)
    int upsertCycle(@Param("userId") Long userId, @Param("provider") String provider,
                    @Param("cycleId") String cycleId, @Param("start") LocalDateTime start,
                    @Param("end") LocalDateTime end, @Param("strain") Double strain,
                    @Param("avgHr") Integer avgHr, @Param("maxHr") Integer maxHr, @Param("kj") Double kj);

    /** The recovery scored for a day already stored. 0 when the day is not. */
    @Modifying
    @Query(value = """
            UPDATE health_days SET recovery_score = :score, hrv_rmssd_ms = :hrv, resting_heart_rate = :rhr,
                spo2_percent = :spo2, skin_temp_celsius = :skinTemp,
                source_sleep_id = COALESCE(:sleepId, source_sleep_id), updated_at = now()
            WHERE user_id = :userId AND provider = :provider AND source_cycle_id = :cycleId
            """, nativeQuery = true)
    int applyRecovery(@Param("userId") Long userId, @Param("provider") String provider,
                      @Param("cycleId") String cycleId, @Param("sleepId") String sleepId,
                      @Param("score") Integer score, @Param("hrv") Double hrv, @Param("rhr") Integer rhr,
                      @Param("spo2") Double spo2, @Param("skinTemp") Double skinTemp);

    /** The main sleep that ended a day already stored. */
    @Modifying
    @Query(value = """
            UPDATE health_days SET source_sleep_id = :sleepId, sleep_start = :start, sleep_end = :end,
                sleep_duration_ms = :duration, time_in_bed_ms = :inBed,
                sleep_performance_percent = :performance, sleep_efficiency_percent = :efficiency,
                respiratory_rate = :respiratory, updated_at = now()
            WHERE user_id = :userId AND provider = :provider AND source_cycle_id = :cycleId
            """, nativeQuery = true)
    int applySleep(@Param("userId") Long userId, @Param("provider") String provider,
                   @Param("cycleId") String cycleId, @Param("sleepId") String sleepId,
                   @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
                   @Param("duration") Long duration, @Param("inBed") Long inBed,
                   @Param("performance") Double performance, @Param("efficiency") Double efficiency,
                   @Param("respiratory") Double respiratory);

    /**
     * A sleep deleted at the provider. WHOOP deletes the recovery with it, so
     * both are cleared from the day; the day's strain stays.
     */
    @Modifying
    @Query(value = """
            UPDATE health_days SET source_sleep_id = NULL, sleep_start = NULL, sleep_end = NULL,
                sleep_duration_ms = NULL, time_in_bed_ms = NULL, sleep_performance_percent = NULL,
                sleep_efficiency_percent = NULL, respiratory_rate = NULL,
                recovery_score = NULL, hrv_rmssd_ms = NULL, resting_heart_rate = NULL,
                spo2_percent = NULL, skin_temp_celsius = NULL, updated_at = now()
            WHERE user_id = :userId AND provider = :provider AND source_sleep_id = :sleepId
            """, nativeQuery = true)
    int clearSleep(@Param("userId") Long userId, @Param("provider") String provider,
                   @Param("sleepId") String sleepId);

    /** Newest day first. */
    @Query("SELECT d FROM HealthDay d WHERE d.userId = :userId ORDER BY d.cycleStart DESC")
    List<HealthDay> findLatest(@Param("userId") Long userId, Pageable page);

    @Modifying
    @Query(value = "DELETE FROM health_days WHERE user_id = :userId AND provider = :provider", nativeQuery = true)
    int deleteAllFor(@Param("userId") Long userId, @Param("provider") String provider);
}
