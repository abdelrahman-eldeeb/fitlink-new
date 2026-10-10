package com.example.fitlink.fitness.repository;

import com.example.fitlink.fitness.model.Run;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * My Runs storage. Every read is scoped by {@code userId} and leaves out runs
 * the source reported deleted; there is no "find by id" without an owner.
 */
public interface RunRepository extends JpaRepository<Run, Long> {

    /**
     * Insert or update one imported run, keyed on (user, source, activity id).
     *
     * <p>ON CONFLICT rather than find-then-save so a manual sync and a webhook
     * for the same activity cannot both insert. Calories and description come
     * only from Strava's single-activity read, not its list, so a list sync
     * (which sends them as null) keeps the values a webhook stored. A run that
     * reappears after a delete event is shown again.
     */
    @Modifying
    @Query(value = """
            INSERT INTO runs (user_id, source, source_activity_id, name, sport_type, start_time,
                distance_meters, moving_time_seconds, elapsed_time_seconds, average_speed_mps, max_speed_mps,
                total_elevation_gain_meters, average_heartrate, max_heartrate, calories,
                start_latitude, start_longitude, end_latitude, end_longitude, route_polyline, description,
                source_deleted_at, created_at, updated_at)
            VALUES (:userId, :source, :activityId, :name, :sportType, :startTime,
                :distance, :moving, :elapsed, :avgSpeed, :maxSpeed,
                :elevation, :avgHr, :maxHr, :calories,
                :startLat, :startLng, :endLat, :endLng, :polyline, :description,
                NULL, now(), now())
            ON CONFLICT (user_id, source, source_activity_id) DO UPDATE SET
                name = EXCLUDED.name,
                sport_type = EXCLUDED.sport_type,
                start_time = EXCLUDED.start_time,
                distance_meters = EXCLUDED.distance_meters,
                moving_time_seconds = EXCLUDED.moving_time_seconds,
                elapsed_time_seconds = EXCLUDED.elapsed_time_seconds,
                average_speed_mps = EXCLUDED.average_speed_mps,
                max_speed_mps = EXCLUDED.max_speed_mps,
                total_elevation_gain_meters = EXCLUDED.total_elevation_gain_meters,
                average_heartrate = EXCLUDED.average_heartrate,
                max_heartrate = EXCLUDED.max_heartrate,
                calories = COALESCE(EXCLUDED.calories, runs.calories),
                start_latitude = EXCLUDED.start_latitude,
                start_longitude = EXCLUDED.start_longitude,
                end_latitude = EXCLUDED.end_latitude,
                end_longitude = EXCLUDED.end_longitude,
                route_polyline = COALESCE(EXCLUDED.route_polyline, runs.route_polyline),
                description = COALESCE(EXCLUDED.description, runs.description),
                source_deleted_at = NULL,
                updated_at = now()
            """, nativeQuery = true)
    int upsert(@Param("userId") Long userId, @Param("source") String source,
               @Param("activityId") String activityId, @Param("name") String name,
               @Param("sportType") String sportType, @Param("startTime") LocalDateTime startTime,
               @Param("distance") Double distance, @Param("moving") Integer moving,
               @Param("elapsed") Integer elapsed, @Param("avgSpeed") Double avgSpeed,
               @Param("maxSpeed") Double maxSpeed, @Param("elevation") Double elevation,
               @Param("avgHr") Double avgHr, @Param("maxHr") Double maxHr,
               @Param("calories") Double calories,
               @Param("startLat") Double startLat, @Param("startLng") Double startLng,
               @Param("endLat") Double endLat, @Param("endLng") Double endLng,
               @Param("polyline") String polyline, @Param("description") String description);

    @Query("""
            SELECT r FROM Run r
            WHERE r.user.id = :userId AND r.sourceDeletedAt IS NULL AND r.startTime >= :from
            ORDER BY r.startTime DESC, r.id DESC
            """)
    Page<Run> pageVisible(@Param("userId") Long userId, @Param("from") LocalDateTime from, Pageable pageable);

    @Query("SELECT r FROM Run r WHERE r.id = :id AND r.user.id = :userId AND r.sourceDeletedAt IS NULL")
    Optional<Run> findVisible(@Param("id") Long id, @Param("userId") Long userId);

    /** Totals over the visible runs from {@code from} on. One indexed scan of
     *  one client's runs; nothing is cached because nothing needs to be. */
    @Query(value = """
            SELECT count(*)                                   AS runs,
                   COALESCE(sum(distance_meters), 0)          AS distance,
                   COALESCE(sum(moving_time_seconds), 0)      AS moving,
                   COALESCE(max(distance_meters), 0)          AS longest,
                   COALESCE(sum(total_elevation_gain_meters), 0) AS elevation,
                   COALESCE(sum(distance_meters) FILTER (WHERE moving_time_seconds > 0
                        AND distance_meters > 0), 0)          AS pacedDistance,
                   COALESCE(sum(moving_time_seconds) FILTER (WHERE moving_time_seconds > 0
                        AND distance_meters > 0), 0)          AS pacedMoving
            FROM runs
            WHERE user_id = :userId AND source_deleted_at IS NULL AND start_time >= :from
            """, nativeQuery = true)
    Totals totals(@Param("userId") Long userId, @Param("from") LocalDateTime from);

    interface Totals {
        long getRuns();
        double getDistance();
        long getMoving();
        double getLongest();
        double getElevation();
        /** Distance and time of the runs that have both — the only fair basis
         *  for an average pace (a treadmill run with no distance must not
         *  slow it, a run with no time must not speed it). */
        double getPacedDistance();
        long getPacedMoving();
    }

    /** Per-period sums. {@code unit} is 'week' (ISO, Monday) or 'month'. */
    @Query(value = """
            SELECT date_trunc(:unit, start_time)              AS bucket,
                   count(*)                                   AS runs,
                   COALESCE(sum(distance_meters), 0)          AS distance,
                   COALESCE(sum(moving_time_seconds), 0)      AS moving
            FROM runs
            WHERE user_id = :userId AND source_deleted_at IS NULL AND start_time >= :from
            GROUP BY 1 ORDER BY 1
            """, nativeQuery = true)
    List<Bucket> buckets(@Param("userId") Long userId, @Param("unit") String unit,
                         @Param("from") LocalDateTime from);

    interface Bucket {
        /** java.util.Date because the driver's type for a native timestamp
         *  differs between versions; the service converts it. */
        java.util.Date getBucket();
        long getRuns();
        double getDistance();
        long getMoving();
    }

    /** The source deleted the activity and FitLink keeps its record hidden. */
    @Modifying
    @Query(value = """
            UPDATE runs SET source_deleted_at = now(), updated_at = now()
            WHERE user_id = :userId AND source = :source AND source_activity_id = :activityId
              AND source_deleted_at IS NULL
            """, nativeQuery = true)
    int markSourceDeleted(@Param("userId") Long userId, @Param("source") String source,
                          @Param("activityId") String activityId);

    /** The source deleted the activity and FitLink is configured to follow. */
    @Modifying
    @Query(value = """
            DELETE FROM runs WHERE user_id = :userId AND source = :source AND source_activity_id = :activityId
            """, nativeQuery = true)
    int deleteBySourceActivity(@Param("userId") Long userId, @Param("source") String source,
                               @Param("activityId") String activityId);

    /** Disconnect with keep-after-disconnect off: that source's runs go. */
    @Modifying
    @Query(value = "DELETE FROM runs WHERE user_id = :userId AND source = :source", nativeQuery = true)
    int deleteAllFromSource(@Param("userId") Long userId, @Param("source") String source);
}
