package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.*;
import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DisputeServiceImpl implements DisputeService {

    private final DisputeRepository  disputeRepository;
    private final BookingRepository  bookingRepository;
    private final UserRepository     userRepository;

    @Override
    @Transactional
    public DisputeResponse raise(RaiseDisputeRequest request) {
        var booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found: " + request.bookingId()));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(booking)
                .classRegistration(null)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());
        return toResponse(d);
    }

    @Override
    @Transactional
    public DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request) {
        Dispute d = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));
        d.setResolutionNotes(request.resolutionNotes());
        d.setRefundIssued(request.refundIssued());
        d.setStatus(DisputeStatus.RESOLVED);
        d.setResolvedAt(LocalDateTime.now());
        return toResponse(disputeRepository.save(d));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DisputeResponse> listOpen() {
        return disputeRepository.findByStatus(DisputeStatus.OPEN)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DisputeResponse getByBookingId(Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No dispute found for booking: " + bookingId));
    }

    // ── helper ────────────────────────────────────────────────────────────────

    public DisputeResponse toResponse(Dispute d) {
        return new DisputeResponse(
                d.getId(),
                d.getBooking() != null ? d.getBooking().getId() : null,
                d.getClassRegistration() != null ? d.getClassRegistration().getId() : null,
                d.getReason(),
                d.getStatus().name(),
                d.getResolutionNotes(),
                d.getRefundIssued(),
                d.getResolvedAt() != null ? d.getResolvedAt().toString() : null
        );
    }
}
