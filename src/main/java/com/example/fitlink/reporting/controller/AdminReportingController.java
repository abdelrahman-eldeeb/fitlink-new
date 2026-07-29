package com.example.fitlink.reporting.controller;

import com.example.fitlink.reporting.dto.ReportingDtos.AdminPlatformMetricsResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.TopPerformersResponse;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.reporting.service.AdminMetricsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminReportingController {

    private final AdminMetricsService adminMetricsService;

    /** US-32a */
    @GetMapping("/metrics")
    public ResponseEntity<AdminPlatformMetricsResponse> getMetrics(
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        return ResponseEntity.ok(adminMetricsService.getPlatformMetrics(period));
    }

    /** US-32b */
    @GetMapping("/top-performers")
    public ResponseEntity<TopPerformersResponse> getTopPerformers() {
        return ResponseEntity.ok(adminMetricsService.getTopPerformers());
    }
}
