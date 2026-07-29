package com.example.fitlink.reporting.controller;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.reporting.dto.ReportingDtos.CoachEarningsResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.CoachOperationalStatsResponse;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.reporting.service.CoachEarningsService;
import com.example.fitlink.reporting.service.CoachOperationalStatsService;
import com.example.fitlink.reporting.service.PdfExportService;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/coaches/{coachProfileId}")
@RequiredArgsConstructor
public class CoachReportingController {

    private final CoachEarningsService coachEarningsService;
    private final CoachOperationalStatsService coachOperationalStatsService;
    private final PdfExportService pdfExportService;
    private final CoachProfileRepository coachProfileRepository;

    /** US-29a */
    @GetMapping("/earnings")
    public ResponseEntity<CoachEarningsResponse> getEarnings(
            @PathVariable Long coachProfileId,
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        return ResponseEntity.ok(coachEarningsService.getEarnings(coachProfileId, period));
    }

    /** US-29b */
    @GetMapping("/operational-stats")
    public ResponseEntity<CoachOperationalStatsResponse> getOperationalStats(
            @PathVariable Long coachProfileId,
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        return ResponseEntity.ok(coachOperationalStatsService.getStats(coachProfileId, period));
    }

    /** US-31 */
    @GetMapping("/earnings/export")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exportEarnings(
            @PathVariable Long coachProfileId,
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        CoachEarningsResponse earnings = coachEarningsService.getEarnings(coachProfileId, period);
        byte[] pdf = pdfExportService.generateCoachEarningsPdf(coach.getUser().getFullName(), period.name(), earnings);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"earnings-" + period.name().toLowerCase() + ".pdf\"")
                .body(pdf);
    }
}
