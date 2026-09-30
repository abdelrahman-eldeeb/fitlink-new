package com.example.fitlink.health.model;

import com.example.fitlink.user.model.ClientProfile;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A free-text note on a client's physical or medical condition (US-09a).
 * noteType distinguishes an injury/limitation from a general medical note
 * (allergies, chronic conditions, medications) so coaches get full context,
 * not just injuries.
 */
@Entity
@Table(name = "health_notes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HealthNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false)
    private ClientProfile client;

    @Enumerated(EnumType.STRING)
    @Column(name = "note_type", nullable = false, length = 20)
    private NoteType noteType;

    @Column(nullable = false, length = 1000)
    private String description;

    /** Optional base64-encoded PDF - lab reports, doctor's letters, etc. */
    @Column(name = "pdf_attachment", columnDefinition = "TEXT")
    private String pdfAttachment;

    /** The file in R2 (phase_bz). When set it wins over {@link #pdfAttachment}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pdf_file_id")
    private com.example.fitlink.file.model.StoredFile pdfFile;

    /** PENDING until admin explicitly approves or rejects. The attachment
     *  is shown to the client in PENDING/APPROVED; hidden when REJECTED. */
    @Column(name = "pdf_status", length = 10)
    @Builder.Default
    private String pdfStatus = "PENDING";

    @Column(name = "pdf_rejection", length = 300)
    private String pdfRejection;

    @CreationTimestamp
    @Column(name = "recorded_at", updatable = false)
    private LocalDateTime recordedAt;
}
