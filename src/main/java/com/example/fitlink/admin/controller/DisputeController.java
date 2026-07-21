package com.example.fitlink.admin.controller;

import com.example.fitlink.admin.dto.AdminDtos.*;
import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.admin.service.DisputeService;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class DisputeController {

    private final DisputeService              disputeService;
    private final DisputeRepository           disputeRepository;
    private final BookingRepository           bookingRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final UserRepository              userRepository;

    // ── Existing endpoints ────────────────────────────────────────────────────

    @PostMapping("/api/disputes")
    public ResponseEntity<DisputeResponse> raise(@RequestBody RaiseDisputeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(disputeService.raise(request));
    }

    @PatchMapping("/api/disputes/{disputeId}/resolve")
    public ResponseEntity<DisputeResponse> resolve(
            @PathVariable Long disputeId, @RequestBody ResolveDisputeRequest request) {
        return ResponseEntity.ok(disputeService.resolve(disputeId, request));
    }

    @GetMapping("/api/disputes/open")
    public ResponseEntity<List<DisputeResponse>> listOpen() {
        return ResponseEntity.ok(disputeService.listOpen());
    }

    @GetMapping("/api/disputes/booking/{bookingId}")
    @Transactional(readOnly = true)
    public ResponseEntity<DisputeResponse> getByBooking(@PathVariable Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(d -> ResponseEntity.ok(toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/api/disputes/{disputeId}/redeem")
    public ResponseEntity<DisputeResponse> redeem(@PathVariable Long disputeId) {
        return ResponseEntity.ok(disputeService.redeem(disputeId));
    }

    // ── New: class registration disputes ─────────────────────────────────────

    @PostMapping("/api/class-registrations/{classRegId}/dispute")
    @Transactional
    public ResponseEntity<DisputeResponse> raiseClassDispute(
            @PathVariable Long classRegId,
            @RequestBody RaiseDisputeRequest request) {
        ClassRegistration reg = classRegistrationRepository.findById(classRegId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + classRegId));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        var d = disputeRepository.save(Dispute.builder()
                .booking(null)
                .classRegistration(reg)
                .raisedBy(user)
                .reason(request.reason())
                .status(com.example.fitlink.admin.model.DisputeStatus.OPEN)
                .build());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(d));
    }

    @GetMapping("/api/class-registrations/{classRegId}/dispute")
    @Transactional(readOnly = true)
    public ResponseEntity<DisputeResponse> getByClassReg(@PathVariable Long classRegId) {
        return disputeRepository.findByClassRegistrationId(classRegId)
                .map(d -> ResponseEntity.ok(toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    private DisputeResponse toResponse(Dispute d) {
        String coachName = null, clientName = null, gymName = null;
        if (d.getBooking() != null) {
            coachName = d.getBooking().getCoach().getUser().getFullName();
            clientName = d.getBooking().getClient().getUser().getFullName();
        } else if (d.getClassRegistration() != null) {
            clientName = d.getClassRegistration().getClient().getUser().getFullName();
            gymName = d.getClassRegistration().getClassSchedule().getGym().getBusinessName();
        }
        return new DisputeResponse(
                d.getId(),
                d.getBooking() != null ? d.getBooking().getId() : null,
                d.getClassRegistration() != null ? d.getClassRegistration().getId() : null,
                d.getReason(),
                d.getStatus() != null ? d.getStatus().name() : null,
                d.getResolutionNotes(),
                d.getRefundIssued(),
                d.getRedeemed(),
                d.getResolvedAt() != null ? d.getResolvedAt().toString() : null,
                coachName,
                clientName,
                gymName
        );
    }
}