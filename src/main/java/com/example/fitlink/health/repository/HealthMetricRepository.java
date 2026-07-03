package com.example.fitlink.health.repository;

import com.example.fitlink.health.model.HealthMetric;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface HealthMetricRepository extends JpaRepository<HealthMetric, Long> {

    @Query("SELECT m FROM HealthMetric m WHERE m.client.id = :clientProfileId ORDER BY m.recordedAt ASC")
    List<HealthMetric> findByClientIdOrderByRecordedAtAsc(@Param("clientProfileId") Long clientProfileId);

    @Query("""
            SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END
            FROM HealthMetric m
            WHERE m.client.id = :clientId
              AND CAST(m.recordedAt AS date) = :date
            """)
    boolean existsByClientIdAndRecordedAtDate(
            @Param("clientId") Long clientId,
            @Param("date") LocalDate date);
}
