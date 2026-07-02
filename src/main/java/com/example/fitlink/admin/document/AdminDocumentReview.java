package com.example.fitlink.admin.document;

import com.example.fitlink.health.model.HealthNote;
import com.example.fitlink.health.repository.HealthNoteRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// ─── DTOs ────────────────────────────────────────────────────────────────────

record PendingDocumentResponse(
        Long id,
        String documentType,          // "COACH_CERTIFICATION" | "HEALTH_NOTE_PDF"
        Long entityId,                // coachProfileId or noteId
        String entityName,            // "Karim Hassan — certification" or "INJURY note #42"
        String status,                // PENDING / APPROVED / REJECTED
        String rejectionReason,
        boolean hasPdf                // always true here, but guard for safety
) {}

record DocumentDetailResponse(
        Long id,
        String documentType,
        Long entityId,
        String entityName,
        String status,
        String rejectionReason,
        String pdfBase64             // full base64 string for in-browser viewing
) {}

record ReviewDocumentRequest(
        String decision,             // APPROVED or REJECTED
        String reason                // required when rejecting
) {}

// ─── Service ─────────────────────────────────────────────────────────────────

@Service
@RequiredArgsConstructor
class AdminDocumentService {

    private final CoachProfileRepository coachProfileRepository;
    private final HealthNoteRepository healthNoteRepository;

    @Transactional(readOnly = true)
    List<PendingDocumentResponse> listAll(String statusFilter) {
        List<PendingDocumentResponse> result = new ArrayList<>();

        coachProfileRepository.findAll().stream()
                .filter(c -> c.getCertificationPdf() != null)
                .filter(c -> statusFilter == null || c.getCertificationPdfStatus().equals(statusFilter))
                .forEach(c -> result.add(new PendingDocumentResponse(
                        c.getId(), "COACH_CERTIFICATION", c.getId(),
                        c.getUser().getFullName() + " — certification",
                        c.getCertificationPdfStatus(),
                        c.getCertificationPdfRejection(), true)));

        healthNoteRepository.findAll().stream()
                .filter(n -> n.getPdfAttachment() != null)
                .filter(n -> statusFilter == null || n.getPdfStatus().equals(statusFilter))
                .forEach(n -> result.add(new PendingDocumentResponse(
                        n.getId(), "HEALTH_NOTE_PDF", n.getId(),
                        n.getNoteType().name() + " note #" + n.getId(),
                        n.getPdfStatus(),
                        n.getPdfRejection(), true)));

        // Pending first, then by id descending
        result.sort(Comparator
                .comparing((PendingDocumentResponse d) -> d.status().equals("PENDING") ? 0 : 1)
                .thenComparing(d -> -d.id()));
        return result;
    }

    @Transactional(readOnly = true)
    DocumentDetailResponse getCertDetail(Long coachProfileId) {
        CoachProfile c = findCoach(coachProfileId);
        if (c.getCertificationPdf() == null)
            throw new ConflictException("This coach has no certification PDF.");
        return new DocumentDetailResponse(
                c.getId(), "COACH_CERTIFICATION", c.getId(),
                c.getUser().getFullName() + " — certification",
                c.getCertificationPdfStatus(), c.getCertificationPdfRejection(),
                c.getCertificationPdf());
    }

    @Transactional(readOnly = true)
    DocumentDetailResponse getNoteDetail(Long noteId) {
        HealthNote n = findNote(noteId);
        if (n.getPdfAttachment() == null)
            throw new ConflictException("This health note has no PDF attachment.");
        return new DocumentDetailResponse(
                n.getId(), "HEALTH_NOTE_PDF", n.getId(),
                n.getNoteType().name() + " note #" + n.getId(),
                n.getPdfStatus(), n.getPdfRejection(),
                n.getPdfAttachment());
    }

    @Transactional
    PendingDocumentResponse reviewCertification(Long coachProfileId, ReviewDocumentRequest req) {
        CoachProfile c = findCoach(coachProfileId);
        applyDecision(req);
        c.setCertificationPdfStatus(req.decision().toUpperCase());
        c.setCertificationPdfRejection("REJECTED".equals(req.decision().toUpperCase()) ? req.reason() : null);
        coachProfileRepository.save(c);
        return new PendingDocumentResponse(c.getId(), "COACH_CERTIFICATION", c.getId(),
                c.getUser().getFullName() + " — certification",
                c.getCertificationPdfStatus(), c.getCertificationPdfRejection(), true);
    }

    @Transactional
    PendingDocumentResponse reviewHealthNote(Long noteId, ReviewDocumentRequest req) {
        HealthNote n = findNote(noteId);
        applyDecision(req);
        n.setPdfStatus(req.decision().toUpperCase());
        n.setPdfRejection("REJECTED".equals(req.decision().toUpperCase()) ? req.reason() : null);
        healthNoteRepository.save(n);
        return new PendingDocumentResponse(n.getId(), "HEALTH_NOTE_PDF", n.getId(),
                n.getNoteType().name() + " note #" + n.getId(),
                n.getPdfStatus(), n.getPdfRejection(), true);
    }

    private void applyDecision(ReviewDocumentRequest req) {
        if (req.decision() == null ||
                (!req.decision().equalsIgnoreCase("APPROVED") && !req.decision().equalsIgnoreCase("REJECTED")))
            throw new ConflictException("Decision must be APPROVED or REJECTED.");
        if (req.decision().equalsIgnoreCase("REJECTED") &&
                (req.reason() == null || req.reason().isBlank()))
            throw new ConflictException("A reason is required when rejecting a document.");
    }

    private CoachProfile findCoach(Long id) {
        return coachProfileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + id));
    }

    private HealthNote findNote(Long id) {
        return healthNoteRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Health note not found: " + id));
    }
}

// ─── Controller ──────────────────────────────────────────────────────────────

@RestController
@RequestMapping("/api/admin/documents")
@RequiredArgsConstructor
class AdminDocumentController {

    private final AdminDocumentService documentService;

    /**
     * Lists all uploaded documents, optionally filtered by status.
     * GET /api/admin/documents          → all
     * GET /api/admin/documents?status=PENDING
     */
    @GetMapping
    public ResponseEntity<List<PendingDocumentResponse>> list(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(documentService.listAll(status));
    }

    /** Returns the full base64 PDF for in-browser viewing (coach certification). */
    @GetMapping("/certification/{coachProfileId}")
    public ResponseEntity<DocumentDetailResponse> getCertDetail(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(documentService.getCertDetail(coachProfileId));
    }

    /** Returns the full base64 PDF for in-browser viewing (health note attachment). */
    @GetMapping("/health-note/{noteId}")
    public ResponseEntity<DocumentDetailResponse> getNoteDetail(@PathVariable Long noteId) {
        return ResponseEntity.ok(documentService.getNoteDetail(noteId));
    }

    @PatchMapping("/certification/{coachProfileId}/review")
    public ResponseEntity<PendingDocumentResponse> reviewCert(
            @PathVariable Long coachProfileId,
            @RequestBody ReviewDocumentRequest request) {
        return ResponseEntity.ok(documentService.reviewCertification(coachProfileId, request));
    }

    @PatchMapping("/health-note/{noteId}/review")
    public ResponseEntity<PendingDocumentResponse> reviewNote(
            @PathVariable Long noteId,
            @RequestBody ReviewDocumentRequest request) {
        return ResponseEntity.ok(documentService.reviewHealthNote(noteId, request));
    }
}
