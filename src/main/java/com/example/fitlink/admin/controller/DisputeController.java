package com.example.fitlink.admin.controller;

import com.example.fitlink.admin.dto.AdminDtos.DisputeResponse;
import com.example.fitlink.admin.dto.AdminDtos.RaiseDisputeRequest;
import com.example.fitlink.admin.dto.AdminDtos.ResolveDisputeRequest;
import com.example.fitlink.admin.service.DisputeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/disputes")
@RequiredArgsConstructor
public class DisputeController {

    private final DisputeService disputeService;

    @PostMapping
    public ResponseEntity<DisputeResponse> raise(@RequestBody RaiseDisputeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(disputeService.raise(request));
    }

    /** US-10c — admin reviews and resolves. */
    @PatchMapping("/{disputeId}/resolve")
    public ResponseEntity<DisputeResponse> resolve(
            @PathVariable Long disputeId, @RequestBody ResolveDisputeRequest request) {
        return ResponseEntity.ok(disputeService.resolve(disputeId, request));
    }

    @GetMapping("/open")
    public ResponseEntity<List<DisputeResponse>> listOpen() {
        return ResponseEntity.ok(disputeService.listOpen());
    }

    /** Client checks this after raising a dispute to see if it's been resolved. */
    @GetMapping("/booking/{bookingId}")
    public ResponseEntity<DisputeResponse> getByBooking(@PathVariable Long bookingId) {
        return ResponseEntity.ok(disputeService.getByBookingId(bookingId));
    }
}
