package com.example.fitlink.workinghours.controller;

import jakarta.validation.Valid;
import com.example.fitlink.workinghours.dto.WorkingHoursDtos.*;
import com.example.fitlink.workinghours.service.WorkingHoursService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class WorkingHoursController {

    private final WorkingHoursService workingHoursService;

    @GetMapping("/api/coaches/{coachProfileId}/working-hours")
    public ResponseEntity<List<WorkingHoursResponse>> get(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(workingHoursService.getForCoach(coachProfileId));
    }

    /** Replaces the coach's whole weekly schedule and regenerates availability
     *  slots for the next 4 weeks. PUT (not PATCH) - always a full replace. */
    @PutMapping("/api/coaches/{coachProfileId}/working-hours")
    public ResponseEntity<List<WorkingHoursResponse>> set(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody SetWorkingHoursRequest request) {
        return ResponseEntity.ok(workingHoursService.setWorkingHours(coachProfileId, request));
    }
}
