package com.example.fitlink.health.repository;

import com.example.fitlink.health.model.HealthMetric;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HealthMetricRepository extends JpaRepository<HealthMetric, Long> {

    /** US-09b — ordered ascending so the series renders left-to-right on a chart. */
    List<HealthMetric> findByClientIdOrderByRecordedAtAsc(Long clientProfileId);
}
