package com.example.fitlink.reporting.controller;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.reporting.dto.ReportingDtos.GymAttendanceChurnResponse;
import com.example.fitlink.reporting.dto.ReportingDtos.GymRevenueResponse;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.reporting.service.GymAttendanceChurnService;
import com.example.fitlink.reporting.service.GymRevenueService;
import com.example.fitlink.reporting.service.PdfExportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/gyms/{gymId}")
@RequiredArgsConstructor
public class GymReportingController {

    private final GymRevenueService gymRevenueService;
    private final GymAttendanceChurnService gymAttendanceChurnService;
    private final PdfExportService pdfExportService;
    private final GymRepository gymRepository;

    /** US-30a */
    @GetMapping("/revenue")
    public ResponseEntity<GymRevenueResponse> getRevenue(
            @PathVariable Long gymId,
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        return ResponseEntity.ok(gymRevenueService.getRevenue(gymId, period));
    }

    /** US-30b */
    @GetMapping("/attendance-churn")
    public ResponseEntity<GymAttendanceChurnResponse> getAttendanceChurn(
            @PathVariable Long gymId,
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        return ResponseEntity.ok(gymAttendanceChurnService.getAttendanceChurn(gymId, period));
    }

    /** US-31 */
    @GetMapping("/revenue/export")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exportRevenue(
            @PathVariable Long gymId,
            @RequestParam(defaultValue = "MONTH") ReportPeriod period) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        GymRevenueResponse revenue = gymRevenueService.getRevenue(gymId, period);
        byte[] pdf = pdfExportService.generateGymRevenuePdf(gym.getBusinessName(), period.name(), revenue);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"revenue-" + period.name().toLowerCase() + ".pdf\"")
                .body(pdf);
    }
}
