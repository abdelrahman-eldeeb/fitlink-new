package com.example.fitlink.fitness.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * A push event from a provider, stored on receipt and processed later by
 * {@code StravaWebhookService} or {@code WhoopWebhookService} (each takes its
 * own provider's rows only).
 *
 * <p>Stored first because Strava expects a 200 within two seconds and
 * processing means a token refresh and an API call. The payload is never
 * trusted for content: processing re-reads the activity from Strava with the
 * owner's own token, so a forged event can at most cause a re-read.
 */
@Entity
@Table(name = "fitness_webhook_events")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FitnessWebhookEvent {

    public enum Status { PENDING, DONE, IGNORED, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FitnessProviderType provider;

    /** "activity" or "athlete". */
    @Column(name = "object_type", nullable = false, length = 20)
    private String objectType;

    @Column(name = "object_id", nullable = false, length = 64)
    private String objectId;

    /** "create", "update" or "delete". */
    @Column(name = "aspect_type", nullable = false, length = 10)
    private String aspectType;

    /** The athlete id the event is about. */
    @Column(name = "owner_id", nullable = false, length = 64)
    private String ownerId;

    @Column(length = 1000)
    private String updates;

    @Column(name = "event_time")
    private LocalDateTime eventTime;

    @Column(name = "received_at", nullable = false)
    @Builder.Default
    private LocalDateTime receivedAt = LocalDateTime.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private Status status = Status.PENDING;

    @Column(nullable = false)
    @Builder.Default
    private Integer attempts = 0;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "last_error", length = 255)
    private String lastError;

    /** WHOOP's trace id (phase_cg): the same on each retry of one delivery,
     *  so a retry is stored once. Strava sends none. */
    @Column(name = "trace_id", length = 100)
    private String traceId;
}
