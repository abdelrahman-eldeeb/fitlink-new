package com.example.fitlink.qr.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One verification attempt, successful or not.
 *
 * <p>Append-only by construction: nothing in the application updates or deletes
 * a row here, and the migration revokes UPDATE and DELETE from PUBLIC so the
 * database will not offer it either. An audit log that can be edited by the
 * code it audits is a log of what somebody wanted to have happened.
 *
 * <p>{@code detail} is the internal reason and never leaves the server — see
 * QrScanOutcome on why the scanner is told less than this row knows.
 */
@Entity
@Table(name = "qr_scan_events")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class QrScanEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Null when the presented token resolved to no credential at all — which
     *  is itself the fact worth recording. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "qr_credential_id")
    private QrCredential credential;

    @Column(name = "public_id")
    private UUID publicId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private QrScanOutcome outcome;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scanner_user_id")
    private User scanner;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(length = 300)
    private String detail;

    @Column(nullable = false)
    @Builder.Default
    private Boolean suspicious = false;

    @Column(name = "suspicion_reason", length = 200)
    private String suspicionReason;

    @CreationTimestamp
    @Column(name = "scanned_at", updatable = false)
    private LocalDateTime scannedAt;
}
