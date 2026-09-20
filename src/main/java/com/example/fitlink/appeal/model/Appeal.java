package com.example.fitlink.appeal.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * US-36 — a suspended user's appeal against their suspension.
 *
 * <p>Not a penalty appeal: those ({@code penalty_appeals}) contest one penalty
 * charge and move money; this contests the suspension and, approved,
 * reinstates the account. Separate tables, separate queues.
 */
@Entity
@Table(name = "appeals")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Appeal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** The appeal itself — what the account says (named for the column). */
    @Column(nullable = false, length = 1000)
    private String reason;

    /** The account's suspension reason when this was submitted (phase_bn), so
     *  the history still says what each appeal was against. */
    @Column(name = "suspension_reason", length = 500)
    private String suspensionReason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private AppealStatus status = AppealStatus.PENDING;

    @Column(name = "admin_notes", length = 500)
    private String adminNotes;

    @CreationTimestamp
    @Column(name = "submitted_at", updatable = false)
    private LocalDateTime submittedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
