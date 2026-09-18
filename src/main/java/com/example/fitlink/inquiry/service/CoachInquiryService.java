package com.example.fitlink.inquiry.service;

import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.inquiry.dto.InquiryDtos.*;
import com.example.fitlink.inquiry.model.CoachInquiry;
import com.example.fitlink.inquiry.model.InquiryStatus;
import com.example.fitlink.inquiry.repository.CoachInquiryRepository;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CoachInquiryService {

    private final CoachInquiryRepository inquiryRepo;
    private final CoachProfileRepository coachProfileRepo;
    private final ClientProfileRepository clientProfileRepo;
    private final BookingRepository bookingRepo;
    private final ClientPackageService clientPackageService;
    private final NotificationService notificationService;

    @Transactional
    public InquiryResponse send(Long coachProfileId, SendInquiryRequest req) {
        CoachProfile coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        ClientProfile client = clientProfileRepo.findById(req.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + req.clientProfileId()));

        ApprovalGate.requireApproved(coach, "send introductions");
        if (Boolean.TRUE.equals(client.getBlockCoachInquiries())) {
            throw new ConflictException("This client is not accepting coach inquiries right now.");
        }

        // Inquiries are for reaching prospective clients only - once someone
        // has actually trained with this coach or holds a package with
        // them, there's nothing left to introduce.
        if (bookingRepo.hasCompletedSessionWithCoach(client.getId(), coach.getId())
                || clientPackageService.hasActivePackageWithCoach(client.getId(), coach.getId())) {
            throw new ConflictException("This client has already trained with you or holds a package with you.");
        }

        CoachInquiry inquiry = inquiryRepo.save(CoachInquiry.builder()
                .coach(coach)
                .client(client)
                .message(req.message())
                .status(InquiryStatus.PENDING)
                .build());

        // An inquiry is unsolicited by definition — the client has never met
        // this coach — so it is only worth sending if they hear about it.
        notificationService.notify(client.getUser().getId(),
                "New coach inquiry",
                coach.getUser().getFullName() + " would like to work with you. "
                        + "Open Inquiries from your profile to reply.",
                "inquiry.received", java.util.Map.of("coach", String.valueOf(coach.getUser().getFullName())));

        return toResponse(inquiry);
    }

    @Transactional
    public InquiryResponse respond(Long inquiryId, RespondInquiryRequest req) {
        CoachInquiry inquiry = inquiryRepo.findById(inquiryId)
                .orElseThrow(() -> new ResourceNotFoundException("Inquiry not found: " + inquiryId));
        inquiry.setStatus(InquiryStatus.valueOf(req.decision().toUpperCase()));
        inquiry.setRespondedAt(LocalDateTime.now());
        return toResponse(inquiryRepo.save(inquiry));
    }

    @Transactional(readOnly = true)
    public List<InquiryResponse> listForCoach(Long coachProfileId) {
        return inquiryRepo.findByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<InquiryResponse> listForClient(Long clientProfileId) {
        return inquiryRepo.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    private InquiryResponse toResponse(CoachInquiry inquiry) {
        return new InquiryResponse(
                inquiry.getId(),
                inquiry.getCoach().getId(), inquiry.getCoach().getUser().getFullName(),
                inquiry.getClient().getId(), inquiry.getClient().getUser().getFullName(),
                inquiry.getMessage(),
                inquiry.getStatus().name(),
                inquiry.getSentAt() == null ? null : inquiry.getSentAt().toString()
        );
    }
}
