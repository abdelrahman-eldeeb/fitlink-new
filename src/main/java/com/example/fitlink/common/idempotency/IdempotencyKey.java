package com.example.fitlink.common.idempotency;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * One client-named attempt at one operation.
 *
 * <p>The row is the claim. Its existence, enforced by a unique index on
 * {@code (user_id, idempotency_key)}, is what makes two simultaneous copies of
 * the same request resolve to one execution — the same trick
 * {@code PaymentRepository.claimForRelease} uses, with the database deciding
 * the winner inside the statement that writes.
 */
@Entity
@Table(name = "idempotency_keys")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class IdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Whatever the client called this attempt. Opaque here. */
    @Column(name = "idempotency_key", nullable = false, length = 200)
    private String idempotencyKey;

    /**
     * Whose attempt it is.
     *
     * <p>Stored as a raw id rather than a {@code @ManyToOne User}: this row is
     * written and read on the hot path of a purchase, and it has no reason to
     * drag a user into the persistence context. It also has to be readable
     * after the request that made it has gone.
     */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Method and path, for the audit trail rather than for matching — the
     *  unique index is on the key alone, scoped to the user. */
    @Column(nullable = false, length = 200)
    private String endpoint;

    /** SHA-256 of the request body, hex. See {@link IdempotencyService}. */
    @Column(name = "request_fingerprint", nullable = false, columnDefinition = "bpchar(64)")
    private String requestFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private IdempotencyState state = IdempotencyState.IN_PROGRESS;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "response_body", columnDefinition = "text")
    private String responseBody;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
