package com.example.fitlink.penalty.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** US-65 — a penalized user's appeal against a single PenaltyCharge. */
@Entity
@Table(name = "penalty_appeals")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PenaltyAppeal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "penalty_charge_id", nullable = false)
    private PenaltyCharge penaltyCharge;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "submitted_by_user_id", nullable = false)
    private User submittedBy;

    @Column(nullable = false, length = 1000)
    private String reason;

    /** Optional base64-encoded evidence image/document. */
    @Column(name = "evidence", columnDefinition = "text")
    private String evidence;

    /** The file in R2 (phase_bz). When set it wins over {@link #evidence}, which
     *  only still holds a value for rows created before R2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evidence_file_id")
    private com.example.fitlink.file.model.StoredFile evidenceFile;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private PenaltyAppealStatus status = PenaltyAppealStatus.PENDING;

    @Column(name = "admin_notes", length = 500)
    private String adminNotes;

    /** Set once APPROVED — how much of the charge was actually credited back. */
    @Column(name = "reversed_amount", precision = 10, scale = 2)
    private BigDecimal reversedAmount;

    @CreationTimestamp
    @Column(name = "submitted_at", updatable = false)
    private LocalDateTime submittedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
