package com.example.fitlink.certification.service;

import jakarta.validation.Valid;
import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.service.FileStorageService;
import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@org.springframework.stereotype.Service
@RequiredArgsConstructor
class CoachCertificationServiceImpl {

    private final CoachCertificationRepository repo;
    private final FileStorageService files;

    @Transactional(readOnly = true)
    List<CertificationResponse> list(Long coachProfileId, boolean approvedOnly) {
        return repo.findByCoachId(coachProfileId).stream()
                .filter(c -> !approvedOnly || "APPROVED".equals(c.getStatus()))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    CertificationResponse add(Long coachProfileId, CreateCertificationRequest req, CoachProfile coach) {
        return toResponse(repo.save(CoachCertification.builder()
                .coach(coach).title(req.title())
                .documentFile(files.store(req.pdfData(), FilePurpose.COACH_CERTIFICATE, coach.getUser().getId()))
                .kind(normalizeKind(req.kind())).status("PENDING").build()));
    }

    /** Anything unrecognised is a training certificate — the same default the
     *  column carries, so an older client that sends no kind keeps working. */
    static String normalizeKind(String kind) {
        return NutritionEligibility.NUTRITION.equalsIgnoreCase(kind)
                ? NutritionEligibility.NUTRITION
                : "TRAINING";
    }

    @Transactional
    void delete(Long certId, Long coachProfileId) {
        CoachCertification cert = repo.findById(certId)
                .orElseThrow(() -> new ResourceNotFoundException("Certification not found: " + certId));
        if (!cert.getCoach().getId().equals(coachProfileId))
            throw new ResourceNotFoundException("Certification does not belong to this coach.");
        // Soft-deletes the file row; a certificate's bytes are kept as the
        // record an approval may have rested on (FilePurpose.keepsBytes).
        files.discard(cert.getDocumentFile());
        repo.delete(cert);
    }

    CertificationResponse toResponse(CoachCertification c) {
        return new CertificationResponse(c.getId(), c.getCoach().getId(), c.getTitle(), c.getKind(),
                c.getStatus(), c.getRejectionReason(), c.getUploadedAt().toString(),
                files.urlOrInline(c.getDocumentFile(), c.getPdfData()),
                FileStorageService.contentTypeOf(c.getDocumentFile(), c.getPdfData()));
    }
}

record CertificationResponse(
        Long id, Long coachProfileId, String title,
        /** "TRAINING" | "NUTRITION" — nutrition unlocks diet plans once approved. */
        String kind,
        String status,
        String rejectionReason, String uploadedAt,
        /** Where to load the document: a signed R2 URL that expires in minutes,
         *  or the inline data URL of a certificate uploaded before R2. */
        String pdfData,
        /** application/pdf, image/png, image/jpeg or image/webp — the URL no
         *  longer says which, and the screens show images and PDFs differently. */
        String contentType
) {}

record CreateCertificationRequest(String title, String pdfData, String kind) {}

@RestController
@RequestMapping("/api/coaches/{coachProfileId}/certifications")
@RequiredArgsConstructor
class CoachCertificationController {

    private final CoachCertificationServiceImpl service;
    private final CoachProfileRepository coachProfileRepository;

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<List<CertificationResponse>> list(
            @PathVariable Long coachProfileId,
            @RequestParam(required = false, defaultValue = "false") boolean approvedOnly) {
        return ResponseEntity.ok(service.list(coachProfileId, approvedOnly));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<CertificationResponse> add(
            @PathVariable Long coachProfileId,
            @Valid @RequestBody CreateCertificationRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(coachProfileId, request, coach));
    }

    @DeleteMapping("/{certId}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long coachProfileId, @PathVariable Long certId) {
        service.delete(certId, coachProfileId);
        return ResponseEntity.noContent().build();
    }
}
