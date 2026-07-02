package com.example.fitlink.health.repository;

import com.example.fitlink.health.model.HealthMetric;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface HealthMetricRepository extends JpaRepository<HealthMetric, Long> {

    List<HealthMetric> findByClientIdOrderByRecordedAtAsc(Long clientProfileId);

    /** Checks the DB-level once-per-day constraint before hitting it. */
    @Query("SELECT COUNT(m) > 0 FROM HealthMetric m " +
           "WHERE m.client.id = :clientId AND CAST(m.recordedAt AS date) = :date")
    boolean existsByClientIdAndRecordedAtDate(
            @Param("clientId") Long clientId,
            @Param("date") LocalDate date);
}
