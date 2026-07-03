package com.example.fitlink.certification.service;

import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

// ─── DTOs ─────────────────────────────────────────────────────────────────────

record AddCertificationRequest(String title, String pdfData) {}

record CertificationResponse(
        Long id,
        Long coachProfileId,
        String title,
        String status,
        String rejectionReason,
        String uploadedAt
) {}

// ─── Service ──────────────────────────────────────────────────────────────────

@Service
@RequiredArgsConstructor
class CoachCertificationService {

    private final CoachCertificationRepository certRepository;
    private final CoachProfileRepository coachProfileRepository;

    @Transactional(readOnly = true)
    List<CertificationResponse> listForCoach(Long coachProfileId) {
        return certRepository.findByCoachIdOrderByUploadedAtDesc(coachProfileId)
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    CertificationResponse add(Long coachProfileId, AddCertificationRequest request) {
        if (request.pdfData() == null || request.pdfData().isBlank())
            throw new ConflictException("PDF data is required.");

        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));

        CoachCertification cert = certRepository.save(CoachCertification.builder()
                .coach(coach)
                .title(request.title() != null && !request.title().isBlank()
                        ? request.title() : "Certification")
                .pdfData(request.pdfData())
                .status("PENDING")
                .build());

        return toResponse(cert);
    }

    @Transactional
    void delete(Long coachProfileId, Long certId) {
        CoachCertification cert = certRepository.findById(certId)
                .orElseThrow(() -> new ResourceNotFoundException("Certification not found: " + certId));
        // Guard: coach can only delete their own certs
        if (!cert.getCoach().getId().equals(coachProfileId))
            throw new ConflictException("This certification does not belong to this coach.");
        certRepository.delete(cert);
    }

    private CertificationResponse toResponse(CoachCertification c) {
        return new CertificationResponse(
                c.getId(), c.getCoach().getId(), c.getTitle(),
                c.getStatus(), c.getRejectionReason(),
                c.getUploadedAt() == null ? null : c.getUploadedAt().toString());
    }
}

// ─── Controller ───────────────────────────────────────────────────────────────

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/certifications")
@RequiredArgsConstructor
public class CoachCertificationController {

    private final CoachCertificationService certService;

    @GetMapping
    public ResponseEntity<List<CertificationResponse>> list(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(certService.listForCoach(coachProfileId));
    }

    @PostMapping
    public ResponseEntity<CertificationResponse> add(
            @PathVariable Long coachProfileId,
            @RequestBody AddCertificationRequest request) {
        return ResponseEntity.ok(certService.add(coachProfileId, request));
    }

    @DeleteMapping("/{certId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long coachProfileId,
            @PathVariable Long certId) {
        certService.delete(coachProfileId, certId);
        return ResponseEntity.noContent().build();
    }
}
