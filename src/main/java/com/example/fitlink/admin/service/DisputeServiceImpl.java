package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.DisputeResponse;
import com.example.fitlink.admin.dto.AdminDtos.RaiseDisputeRequest;
import com.example.fitlink.admin.dto.AdminDtos.ResolveDisputeRequest;
import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
/** US-10c - either party (client or coach) can raise() a dispute against a
 *  booking; only admin calls resolve(). The actual refund (if any) is a
 *  manual Paymob action triggered by admin outside this code path - this
 *  service just records that a refund WAS issued, it doesn't process one. */
public class DisputeServiceImpl implements DisputeService {

    private final DisputeRepository disputeRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public DisputeResponse raise(RaiseDisputeRequest request) {
        Booking booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + request.bookingId()));
        User raisedBy = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + request.raisedByUserId()));

        Dispute dispute = disputeRepository.save(Dispute.builder()
                .booking(booking)
                .raisedBy(raisedBy)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .refundIssued(false)
                .build());

        return toResponse(dispute);
    }

    @Override
    @Transactional
    public DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request) {
        Dispute dispute = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));

        dispute.setStatus(DisputeStatus.RESOLVED);
        dispute.setResolutionNotes(request.resolutionNotes());
        dispute.setRefundIssued(Boolean.TRUE.equals(request.refundIssued()));
        dispute.setResolvedAt(LocalDateTime.now());

        // Actual Paymob refund call (if refundIssued) sits behind PaymentService /
        // PaymentGateway in the payment package — wired here once that flow exists
        // beyond this story batch's scope.

        return toResponse(disputeRepository.save(dispute));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DisputeResponse> listOpen() {
        return disputeRepository.findByStatus(DisputeStatus.OPEN).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DisputeResponse getByBookingId(Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(this::toResponse)
                .orElseThrow(() -> new com.example.fitlink.common.exception.ResourceNotFoundException(
                        "No dispute found for booking: " + bookingId));
    }

    private DisputeResponse toResponse(Dispute dispute) {
        return new DisputeResponse(
                dispute.getId(),
                dispute.getBooking().getId(),
                dispute.getReason(),
                dispute.getStatus().name(),
                dispute.getResolutionNotes(),
                dispute.getRefundIssued(),
                dispute.getResolvedAt() == null ? null : dispute.getResolvedAt().toString()
        );
    }
}
