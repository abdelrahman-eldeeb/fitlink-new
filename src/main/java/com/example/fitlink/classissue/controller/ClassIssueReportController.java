package com.example.fitlink.classissue.controller;

import jakarta.validation.Valid;
import com.example.fitlink.classissue.dto.ClassIssueDtos.*;
import com.example.fitlink.classissue.service.ClassIssueReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ClassIssueReportController {

    private final ClassIssueReportService issueService;

    @PostMapping("/api/gyms/{gymId}/classes/{classScheduleId}/issues")
    public ResponseEntity<ClassIssueReportResponse> raise(
            @PathVariable Long gymId, @PathVariable Long classScheduleId,
            @Valid @RequestBody RaiseClassIssueRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(issueService.raise(gymId, classScheduleId, request));
    }

    @GetMapping("/api/gyms/{gymId}/class-issues")
    public ResponseEntity<List<ClassIssueReportResponse>> listForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(issueService.listForGym(gymId));
    }

    @GetMapping("/api/admin/class-issues/open")
    public ResponseEntity<List<ClassIssueReportResponse>> listOpen() {
        return ResponseEntity.ok(issueService.listOpen());
    }

    @PatchMapping("/api/admin/class-issues/{issueId}/resolve")
    public ResponseEntity<ClassIssueReportResponse> resolve(
            @PathVariable Long issueId, @Valid @RequestBody ResolveClassIssueRequest request) {
        return ResponseEntity.ok(issueService.resolve(issueId, request));
    }
}
