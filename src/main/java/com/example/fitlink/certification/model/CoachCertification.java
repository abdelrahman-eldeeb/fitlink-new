package com.example.fitlink.certification.model;

import com.example.fitlink.common.validation.StoredDocumentPolicy;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "coach_certifications")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CoachCertification {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false)
    private CoachProfile coach;

    @Column(nullable = false, length = 200)
    @Builder.Default
    private String title = "Certification";

    /** "TRAINING" (the default, and the one signup requires) or "NUTRITION".
     *  Nutrition is optional and unlocks diet plans once approved — see
     *  {@link com.example.fitlink.certification.service.NutritionEligibility}. */
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String kind = "TRAINING";

    /** Base64-encoded PDF. */
    @Column(name = "pdf_data", columnDefinition = "TEXT")
    private String pdfData;

    /** The file in R2 (phase_bz). When set it wins over {@link #pdfData}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_file_id")
    private com.example.fitlink.file.model.StoredFile documentFile;

    /** PENDING until admin explicitly approves or rejects.
     *  Visible to the coach and admin while PENDING or APPROVED;
     *  hidden from all views when REJECTED. */
    @Column(nullable = false, length = 10)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "rejection_reason", length = 300)
    private String rejectionReason;

    /** When admin rejected this certificate; null otherwise. Thirty days on,
     *  its document is deleted from storage (phase_ca). */
    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @CreationTimestamp
    @Column(name = "uploaded_at", updatable = false)
    private LocalDateTime uploadedAt;

    /**
     * The last line of defence, and the only one that cannot be walked past.
     *
     * <p>Validating at the service was correct and incomplete: it holds for the
     * call sites that exist, and says nothing about the next endpoint, the next
     * admin tool or the next import script. Hibernate runs this on every insert
     * and update, so the rule belongs to the data rather than to whoever
     * remembered to call it.
     *
     * <p>Verified against the live database before this was added — every
     * existing row already conforms, so no stored record becomes unsaveable.
     */
    @jakarta.persistence.PrePersist
    @jakarta.persistence.PreUpdate
    void validateStoredMedia() {
        StoredDocumentPolicy.validate(pdfData, "Certification");
    }

}
