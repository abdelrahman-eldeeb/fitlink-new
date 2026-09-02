package com.example.fitlink.booking.controller;

import jakarta.validation.Valid;
import com.example.fitlink.booking.dto.BookingDtos.AvailabilitySlotResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateAvailabilitySlotRequest;
import com.example.fitlink.booking.dto.BookingDtos.UpdateAvailabilitySlotRequest;
import com.example.fitlink.booking.service.AvailabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/availability")
@RequiredArgsConstructor
public class AvailabilityController {

    private final AvailabilityService availabilityService;

    /** US-05a — coach manually opens a slot. */
    @PostMapping
    public ResponseEntity<AvailabilitySlotResponse> createSlot(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateAvailabilitySlotRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(availabilityService.createSlot(coachProfileId, request));
    }

    /** US-05a — client views open slots before booking. */
    @GetMapping
    public ResponseEntity<List<AvailabilitySlotResponse>> listOpenSlots(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate) {
        return ResponseEntity.ok(availabilityService.listOpenSlots(coachProfileId, fromDate));
    }

    /** US-43a — includes booked slots too, so a client can join a waitlist
     *  for a specific taken slot instead of only seeing open ones. */
    @GetMapping("/all")
    public ResponseEntity<List<AvailabilitySlotResponse>> listUpcomingSlots(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate) {
        return ResponseEntity.ok(availabilityService.listUpcomingSlots(coachProfileId, fromDate));
    }

    /** Retime a slot, or change how many clients it seats. Also how a gym
     *  edits the slots it generated for one of its affiliated coaches. */
    @PatchMapping("/{slotId}")
    public ResponseEntity<AvailabilitySlotResponse> updateSlot(
            @PathVariable Long coachProfileId, @PathVariable Long slotId,
            @Valid @RequestBody UpdateAvailabilitySlotRequest request) {
        return ResponseEntity.ok(availabilityService.updateSlot(coachProfileId, slotId, request));
    }

    /** Coach withdraws an unbooked slot, until 04:00 on the slot's own day. */
    @DeleteMapping("/{slotId}")
    public ResponseEntity<Void> cancelSlot(
            @PathVariable Long coachProfileId, @PathVariable Long slotId) {
        availabilityService.cancelSlot(coachProfileId, slotId);
        return ResponseEntity.noContent().build();
    }
}
