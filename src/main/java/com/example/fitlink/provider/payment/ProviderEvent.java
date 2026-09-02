package com.example.fitlink.provider.payment;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** One webhook, and what was decided about it. See phase_ao. */
@Entity
@Table(name = "provider_events")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProviderEvent {

    /** What happened to a verified callback. Every one of these is recorded —
     *  a refusal is more interesting than a success, and a webhook that was
     *  rejected without a trace is a support ticket nobody can answer. */
    public enum Outcome {
        PROCESSED,
        IGNORED_NOT_PAID,
        REJECTED_NO_MATCH,
        REJECTED_AMOUNT
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String provider;

    @Column(name = "event_id", nullable = false, length = 200)
    private String eventId;

    @Column(name = "provider_reference", length = 200)
    private String providerReference;

    @Column(name = "payload_sha256", nullable = false, columnDefinition = "bpchar(64)")
    private String payloadSha256;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Outcome outcome;

    @Column(length = 500)
    private String detail;

    @Column(name = "received_at", nullable = false)
    @Builder.Default
    private LocalDateTime receivedAt = LocalDateTime.now();
}
