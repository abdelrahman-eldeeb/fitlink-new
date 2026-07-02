package com.example.fitlink.schedule.controller;

import com.example.fitlink.schedule.dto.ScheduleDtos.ClassScheduleResponse;
import com.example.fitlink.schedule.dto.ScheduleDtos.CreateClassScheduleRequest;
import com.example.fitlink.schedule.dto.ScheduleDtos.RegisterForClassRequest;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.schedule.service.ClassScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class ClassScheduleController {

    private final ClassScheduleService classScheduleService;
    private final ClassRegistrationService classRegistrationService;

    /** US-08 — gym creates a class with a defined slot capacity. */
    @PostMapping("/api/gyms/{gymId}/classes")
    public ResponseEntity<ClassScheduleResponse> createClass(
            @PathVariable Long gymId,
            @RequestBody CreateClassScheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(classScheduleService.createClass(gymId, request));
    }

    /** US-08 — clients view upcoming classes with real-time availability. */
    @GetMapping("/api/gyms/{gymId}/classes")
    public ResponseEntity<List<ClassScheduleResponse>> listUpcoming(
            @PathVariable Long gymId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate) {
        return ResponseEntity.ok(classScheduleService.listUpcomingForGym(gymId, fromDate));
    }

    @GetMapping("/api/classes/{classScheduleId}")
    public ResponseEntity<ClassScheduleResponse> getById(@PathVariable Long classScheduleId) {
        return ResponseEntity.ok(classScheduleService.getById(classScheduleId));
    }

    /** US-08 — client registers, decrementing the real-time slot count. */
    @PostMapping("/api/classes/{classScheduleId}/registrations")
    public ResponseEntity<Void> register(
            @PathVariable Long classScheduleId,
            @RequestBody RegisterForClassRequest request) {
        classRegistrationService.register(classScheduleId, request.clientProfileId());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/api/classes/{classScheduleId}/registrations/{clientProfileId}")
    public ResponseEntity<Void> cancel(
            @PathVariable Long classScheduleId,
            @PathVariable Long clientProfileId) {
        classRegistrationService.cancel(classScheduleId, clientProfileId);
        return ResponseEntity.noContent().build();
    }

    /** Gym manager or coach edits the total number of slots for a class. */
    @PatchMapping("/api/classes/{classScheduleId}/slots")
    public ResponseEntity<ClassScheduleResponse> updateSlots(
            @PathVariable Long classScheduleId,
            @RequestParam int totalSlots) {
        return ResponseEntity.ok(classScheduleService.updateTotalSlots(classScheduleId, totalSlots));
    }
}
