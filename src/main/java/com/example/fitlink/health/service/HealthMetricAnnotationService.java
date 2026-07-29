package com.example.fitlink.health.service;

import com.example.fitlink.health.dto.HealthDtos.AddHealthMetricAnnotationRequest;
import com.example.fitlink.health.dto.HealthDtos.HealthMetricAnnotationResponse;

import java.util.List;

/** US-57b. */
public interface HealthMetricAnnotationService {

    HealthMetricAnnotationResponse addAnnotation(Long healthMetricId, AddHealthMetricAnnotationRequest request);

    List<HealthMetricAnnotationResponse> listForMetric(Long healthMetricId);
}
