package com.example.fitlink.pkg.model;

import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * One walk-in on a package pass (phase_bs, owner brief 2026-09-25).
 *
 * <p>A scan of the pass is attendance, never a session: on a session-count
 * package the visit waits as ATTENDED — holding one session the way a live
 * booking does — until the package's coach marks it COMPLETED, which takes the
 * session. On a time-based package it is the attendance record behind the
 * visit's loyalty points, and there is nothing to complete.
 */
@Entity
@Table(name = "package_visits")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PackageVisit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_package_id", nullable = false)
    private ClientPackage clientPackage;

    /** The package's coach at the scan: the one who completes it. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id")
    private CoachProfile coach;

    /** The pass code that was scanned — one visit per code. */
    @Column(name = "qr_credential_id", unique = true)
    private Long qrCredentialId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scanned_by_user_id")
    private User scannedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private PackageVisitStatus status;

    @Column(name = "attended_at", nullable = false)
    private LocalDateTime attendedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "completed_by_user_id")
    private User completedBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** This visit took a session off the package. */
    @Column(name = "session_used", nullable = false)
    @Builder.Default
    private Boolean sessionUsed = false;

    /** The loyalty points this visit's scan earned (0 for a suspended client). */
    @Column(name = "points_awarded", nullable = false)
    @Builder.Default
    private Integer pointsAwarded = 0;
}
