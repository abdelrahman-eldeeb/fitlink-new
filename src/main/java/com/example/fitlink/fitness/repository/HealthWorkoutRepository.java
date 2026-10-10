package com.example.fitlink.fitness.repository;

import com.example.fitlink.fitness.model.HealthWorkout;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/** My Health's workouts (phase_cg). Scoped by {@code userId} like the days. */
public interface HealthWorkoutRepository extends JpaRepository<HealthWorkout, Long> {

    @Modifying
    @Query(value = """
            INSERT INTO health_workouts (user_id, provider, source_workout_id, sport_name, started_at, ended_at,
                strain, average_heart_rate, max_heart_rate, kilojoules, distance_meters, created_at, updated_at)
            VALUES (:userId, :provider, :workoutId, :sport, :start, :end, :strain, :avgHr, :maxHr, :kj, :distance,
                now(), now())
            ON CONFLICT (user_id, provider, source_workout_id) DO UPDATE SET
                sport_name = EXCLUDED.sport_name,
                started_at = EXCLUDED.started_at,
                ended_at = EXCLUDED.ended_at,
                strain = EXCLUDED.strain,
                average_heart_rate = EXCLUDED.average_heart_rate,
                max_heart_rate = EXCLUDED.max_heart_rate,
                kilojoules = EXCLUDED.kilojoules,
                distance_meters = EXCLUDED.distance_meters,
                updated_at = now()
            """, nativeQuery = true)
    int upsert(@Param("userId") Long userId, @Param("provider") String provider,
               @Param("workoutId") String workoutId, @Param("sport") String sport,
               @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
               @Param("strain") Double strain, @Param("avgHr") Integer avgHr, @Param("maxHr") Integer maxHr,
               @Param("kj") Double kj, @Param("distance") Double distance);

    @Modifying
    @Query(value = """
            DELETE FROM health_workouts WHERE user_id = :userId AND provider = :provider
              AND source_workout_id = :workoutId
            """, nativeQuery = true)
    int deleteBySource(@Param("userId") Long userId, @Param("provider") String provider,
                       @Param("workoutId") String workoutId);

    @Query("SELECT w FROM HealthWorkout w WHERE w.userId = :userId ORDER BY w.startedAt DESC")
    List<HealthWorkout> findLatest(@Param("userId") Long userId, Pageable page);

    @Modifying
    @Query(value = "DELETE FROM health_workouts WHERE user_id = :userId AND provider = :provider", nativeQuery = true)
    int deleteAllFor(@Param("userId") Long userId, @Param("provider") String provider);
}
