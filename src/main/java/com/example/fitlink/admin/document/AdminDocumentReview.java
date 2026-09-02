package com.example.fitlink.admin.document;

import jakarta.validation.Valid;
import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.health.model.HealthNote;
import com.example.fitlink.health.repository.HealthNoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// ─── DTOs ─────────────────────────────────────────────────────────────────────

record PendingDocumentResponse(
        Long id,
        String documentType,          // "COACH_CERTIFICATION" | "HEALTH_NOTE_PDF"
        Long entityId,
        String entityName,
        String status,
        String rejectionReason,
        /**
         * "TRAINING" | "NUTRITION" on a certification, null on a health note.
         *
         * Worth surfacing rather than leaving admin to infer it from the title:
         * approving a NUTRITION certificate is not just filing a document, it
         * hands the coach the ability to sell and write diet plans.
         */
        String kind
) {}

record DocumentDetailResponse(
        Long id,
        String documentType,
        Long entityId,
        String entityName,
        String status,
        String rejectionReason,
        String pdfBase64,
        String kind
) {}

record ReviewDocumentRequest(
        String decision,
        String reason
) {}

// ─── Service ──────────────────────────────────────────────────────────────────

@Service
@RequiredArgsConstructor
class AdminDocumentService {

    private final CoachCertificationRepository certRepository;
    private final HealthNoteRepository noteRepository;
    private final com.example.fitlink.common.notification.NotificationService notificationService;

    @Transactional(readOnly = true)
    List<PendingDocumentResponse> listAll(String statusFilter) {
        List<PendingDocumentResponse> result = new ArrayList<>();

        // Coach certifications (multi-cert table)
        List<CoachCertification> certs = (statusFilter == null)
                ? certRepository.findAllByOrderByUploadedAtDesc()
                : certRepository.findByStatusOrderByUploadedAtDesc(statusFilter);

        certs.forEach(c -> result.add(new PendingDocumentResponse(
                c.getId(), "COACH_CERTIFICATION", c.getId(),
                c.getCoach().getUser().getFullName() + " — " + c.getTitle(),
                c.getStatus(), c.getRejectionReason(), c.getKind())));

        // Health note PDFs
        noteRepository.findAll().stream()
                .filter(n -> n.getPdfAttachment() != null)
                .filter(n -> statusFilter == null || n.getPdfStatus().equals(statusFilter))
                .forEach(n -> result.add(new PendingDocumentResponse(
                        n.getId(), "HEALTH_NOTE_PDF", n.getId(),
                        n.getClient().getUser().getFullName()
                                + " — " + n.getNoteType().name() + " note",
                        n.getPdfStatus(), n.getPdfRejection(), null)));

        // Pending first, then newest first
        result.sort(Comparator
                .comparing((PendingDocumentResponse d) -> d.status().equals("PENDING") ? 0 : 1)
                .thenComparing(d -> -d.id()));
        return result;
    }

    @Transactional(readOnly = true)
    DocumentDetailResponse getCertDetail(Long certId) {
        CoachCertification c = certRepository.findById(certId)
                .orElseThrow(() -> new ResourceNotFoundException("Certification not found: " + certId));
        return new DocumentDetailResponse(
                c.getId(), "COACH_CERTIFICATION", c.getId(),
                c.getCoach().getUser().getFullName() + " — " + c.getTitle(),
                c.getStatus(), c.getRejectionReason(), c.getPdfData(), c.getKind());
    }

    @Transactional(readOnly = true)
    DocumentDetailResponse getNoteDetail(Long noteId) {
        HealthNote n = noteRepository.findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Health note not found: " + noteId));
        if (n.getPdfAttachment() == null)
            throw new ConflictException("This health note has no PDF attachment.");
        return new DocumentDetailResponse(
                n.getId(), "HEALTH_NOTE_PDF", n.getId(),
                n.getClient().getUser().getFullName()
                        + " — " + n.getNoteType().name() + " note",
                n.getPdfStatus(), n.getPdfRejection(), n.getPdfAttachment(), null);
    }

    @Transactional
    PendingDocumentResponse reviewCert(Long certId, ReviewDocumentRequest req) {
        CoachCertification c = certRepository.findById(certId)
                .orElseThrow(() -> new ResourceNotFoundException("Certification not found: " + certId));
        applyDecision(req);
        c.setStatus(req.decision().toUpperCase());
        c.setRejectionReason("REJECTED".equalsIgnoreCase(req.decision()) ? req.reason() : null);
        certRepository.save(c);

        // A nutrition certificate is called out by name because approving it
        // grants a capability — the coach can suddenly sell diet-plan packages
        // and write plans, which is worth more than "document approved".
        boolean approved = "APPROVED".equals(c.getStatus());
        boolean nutrition = NutritionEligibility.NUTRITION.equals(c.getKind());
        notificationService.notify(c.getCoach().getUser().getId(),
                approved ? "Certification approved" : "Certification rejected",
                approved
                        ? (nutrition
                            ? "Your nutrition certification was approved. You can now sell packages"
                              + " that include a diet plan and write those plans."
                            : "Your certification \"" + c.getTitle() + "\" was approved.")
                        : "Your certification \"" + c.getTitle() + "\" was rejected: " + c.getRejectionReason(),
                approved ? (nutrition ? "cert.nutritionApproved" : "cert.approved") : "cert.rejected", java.util.Map.of("title", String.valueOf(c.getTitle()), "reason", String.valueOf(c.getRejectionReason())));
        return new PendingDocumentResponse(c.getId(), "COACH_CERTIFICATION", c.getId(),
                c.getCoach().getUser().getFullName() + " — " + c.getTitle(),
                c.getStatus(), c.getRejectionReason(), c.getKind());
    }

    @Transactional
    PendingDocumentResponse reviewNote(Long noteId, ReviewDocumentRequest req) {
        HealthNote n = noteRepository.findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Health note not found: " + noteId));
        applyDecision(req);
        n.setPdfStatus(req.decision().toUpperCase());
        n.setPdfRejection("REJECTED".equalsIgnoreCase(req.decision()) ? req.reason() : null);
        noteRepository.save(n);
        return new PendingDocumentResponse(n.getId(), "HEALTH_NOTE_PDF", n.getId(),
                n.getNoteType().name() + " note #" + n.getId(),
                n.getPdfStatus(), n.getPdfRejection(), null);
    }

    private void applyDecision(ReviewDocumentRequest req) {
        if (req.decision() == null ||
                (!req.decision().equalsIgnoreCase("APPROVED")
                        && !req.decision().equalsIgnoreCase("REJECTED")))
            throw new BadRequestException("Decision must be APPROVED or REJECTED.");
        if (req.decision().equalsIgnoreCase("REJECTED")
                && (req.reason() == null || req.reason().isBlank()))
            throw new BadRequestException("A reason is required when rejecting a document.");
    }
}

// ─── Controller ───────────────────────────────────────────────────────────────

@RestController
@RequestMapping("/api/admin/documents")
@RequiredArgsConstructor
class AdminDocumentController {

    private final AdminDocumentService documentService;

    @GetMapping
    public ResponseEntity<List<PendingDocumentResponse>> list(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(documentService.listAll(status));
    }

    @GetMapping("/certification/{certId}")
    public ResponseEntity<DocumentDetailResponse> getCert(@PathVariable Long certId) {
        return ResponseEntity.ok(documentService.getCertDetail(certId));
    }

    @GetMapping("/health-note/{noteId}")
    public ResponseEntity<DocumentDetailResponse> getNote(@PathVariable Long noteId) {
        return ResponseEntity.ok(documentService.getNoteDetail(noteId));
    }

    @PatchMapping("/certification/{certId}/review")
    public ResponseEntity<PendingDocumentResponse> reviewCert(
            @PathVariable Long certId,
            @Valid @RequestBody ReviewDocumentRequest request) {
        return ResponseEntity.ok(documentService.reviewCert(certId, request));
    }

    @PatchMapping("/health-note/{noteId}/review")
    public ResponseEntity<PendingDocumentResponse> reviewNote(
            @PathVariable Long noteId,
            @Valid @RequestBody ReviewDocumentRequest request) {
        return ResponseEntity.ok(documentService.reviewNote(noteId, request));
    }
}
