package com.example.fitlink.health.service;

import com.example.fitlink.health.dto.HealthDtos.HealthMetricResponse;
import com.example.fitlink.health.dto.HealthDtos.LogHealthMetricRequest;

import java.util.List;

public interface HealthMetricService {

    /** US-09a — client logs a body metric reading. */
    HealthMetricResponse logMetric(Long clientProfileId, LogHealthMetricRequest request);

    /** US-09b — time series ordered ascending, ready for charting. */
    List<HealthMetricResponse> getProgressSeries(Long clientProfileId);
}
