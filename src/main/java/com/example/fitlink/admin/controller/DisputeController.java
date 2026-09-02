package com.example.fitlink.admin.controller;

import jakarta.validation.Valid;
import com.example.fitlink.admin.dto.AdminDtos.*;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.admin.service.DisputeMapper;
import com.example.fitlink.admin.service.DisputeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class DisputeController {

    private final DisputeService    disputeService;
    private final DisputeRepository disputeRepository;

    // ── Existing endpoints ────────────────────────────────────────────────────

    @PostMapping("/api/disputes")
    public ResponseEntity<DisputeResponse> raise(@Valid @RequestBody RaiseDisputeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(disputeService.raise(request));
    }

    @PatchMapping("/api/disputes/{disputeId}/resolve")
    public ResponseEntity<DisputeResponse> resolve(
            @PathVariable Long disputeId, @Valid @RequestBody ResolveDisputeRequest request) {
        return ResponseEntity.ok(disputeService.resolve(disputeId, request));
    }

    @GetMapping("/api/disputes/open")
    public ResponseEntity<List<DisputeResponse>> listOpen() {
        return ResponseEntity.ok(disputeService.listOpen());
    }

    /**
     * Everything this user has reported — the client's "Reported sessions"
     * screen, which is where a report lives while it waits on an admin.
     *
     * <p>Keyed by userId, matching how the dispute records who raised it, and
     * matching the notifications endpoint next door.
     */
    @GetMapping("/api/users/{userId}/disputes")
    @Transactional(readOnly = true)
    public ResponseEntity<List<DisputeResponse>> listForUser(@PathVariable Long userId) {
        return ResponseEntity.ok(disputeRepository.findByRaisedByUserId(userId).stream()
                .map(DisputeMapper::toResponse)
                .toList());
    }

    @GetMapping("/api/disputes/booking/{bookingId}")
    @Transactional(readOnly = true)
    public ResponseEntity<DisputeResponse> getByBooking(@PathVariable Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(d -> ResponseEntity.ok(DisputeMapper.toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/api/disputes/{disputeId}/redeem")
    public ResponseEntity<DisputeResponse> redeem(@PathVariable Long disputeId) {
        return ResponseEntity.ok(disputeService.redeem(disputeId));
    }

    // ── New: class registration disputes ─────────────────────────────────────

    @PostMapping("/api/class-registrations/{classRegId}/dispute")
    public ResponseEntity<DisputeResponse> raiseClassDispute(
            @PathVariable Long classRegId,
            @Valid @RequestBody RaiseDisputeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(disputeService.raiseForClass(classRegId, request));
    }

    @GetMapping("/api/class-registrations/{classRegId}/dispute")
    @Transactional(readOnly = true)
    public ResponseEntity<DisputeResponse> getByClassReg(@PathVariable Long classRegId) {
        return disputeRepository.findByClassRegistrationId(classRegId)
                .map(d -> ResponseEntity.ok(DisputeMapper.toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    // ── Package and membership disputes ──────────────────────────────────────
    // Same pair of routes as a class: raise one, and read back the one that
    // exists so the card knows not to offer raising another.

    @PostMapping("/api/client-packages/{clientPackageId}/dispute")
    public ResponseEntity<DisputeResponse> raisePackageDispute(
            @PathVariable Long clientPackageId,
            @Valid @RequestBody RaiseDisputeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(disputeService.raiseForPackage(clientPackageId, request));
    }

    @GetMapping("/api/client-packages/{clientPackageId}/dispute")
    @Transactional(readOnly = true)
    public ResponseEntity<DisputeResponse> getByClientPackage(@PathVariable Long clientPackageId) {
        return disputeRepository.findByClientPackageId(clientPackageId)
                .map(d -> ResponseEntity.ok(DisputeMapper.toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/api/client-memberships/{clientMembershipId}/dispute")
    public ResponseEntity<DisputeResponse> raiseMembershipDispute(
            @PathVariable Long clientMembershipId,
            @Valid @RequestBody RaiseDisputeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(disputeService.raiseForMembership(clientMembershipId, request));
    }

    @GetMapping("/api/client-memberships/{clientMembershipId}/dispute")
    @Transactional(readOnly = true)
    public ResponseEntity<DisputeResponse> getByClientMembership(@PathVariable Long clientMembershipId) {
        return disputeRepository.findByClientMembershipId(clientMembershipId)
                .map(d -> ResponseEntity.ok(DisputeMapper.toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }
}