package com.example.fitlink.certification.model;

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

    /** Base64-encoded PDF. */
    @Column(name = "pdf_data", nullable = false, columnDefinition = "TEXT")
    private String pdfData;

    /** PENDING until admin explicitly approves or rejects.
     *  Visible to the coach and admin while PENDING or APPROVED;
     *  hidden from all views when REJECTED. */
    @Column(nullable = false, length = 10)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "rejection_reason", length = 300)
    private String rejectionReason;

    @CreationTimestamp
    @Column(name = "uploaded_at", updatable = false)
    private LocalDateTime uploadedAt;
}
