package com.example.fitlink.health.repository;

import com.example.fitlink.health.model.HealthMetricAnnotation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HealthMetricAnnotationRepository extends JpaRepository<HealthMetricAnnotation, Long> {

    List<HealthMetricAnnotation> findByHealthMetricIdOrderByCreatedAtDesc(Long healthMetricId);
}
