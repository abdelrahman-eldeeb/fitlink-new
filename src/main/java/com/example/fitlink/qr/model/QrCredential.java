package com.example.fitlink.qr.model;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A single settlement credential — the thing a QR image is a picture of.
 *
 * <p>Nothing here is derived from the image. The image carries an opaque random
 * string; this row carries every fact about it, and verification is a lookup
 * rather than a decode. That is the whole design: a photograph of the QR is a
 * photograph of a pointer, and the pointer is single-use, short-lived, and
 * bound to both a holder and an authorised scanner.
 */
@Entity
@Table(name = "qr_credentials")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class QrCredential {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The handle everything outside the database uses. A UUID and not {@code
     *  id}, because it travels in admin URLs and audit rows — a sequential id
     *  there would leak the total number of credentials and let one be guessed
     *  from a neighbour. */
    @Column(name = "public_id", nullable = false, unique = true)
    private UUID publicId;

    /** SHA-256 hex of the raw token. The only column verification reads. */
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    /** The raw token under AES-GCM (see TokenCipher), so the holder's image can
     *  be redrawn without the server holding a plaintext credential. Never
     *  returned by any endpoint, never logged. */
    @Column(name = "token_encrypted", nullable = false, columnDefinition = "text")
    private String tokenEncrypted;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private QrPurpose purpose;

    /** Decides what a successful scan *does* — see {@link QrSettlementMode}. */
    @Enumerated(EnumType.STRING)
    @Column(name = "settlement_mode", nullable = false, length = 16)
    private QrSettlementMode settlementMode;

    // ── exactly one subject, per ck_qr_one_subject ───────────────────────────
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "booking_id")
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "class_registration_id")
    private ClassRegistration classRegistration;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "client_package_id")
    private ClientPackage clientPackage;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "client_membership_id")
    private ClientMembership clientMembership;

    /** Holder binding — whose credential this is. A scan that settles somebody
     *  else's transaction is the thing this column exists to make impossible. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_user_id", nullable = false)
    private User subject;

    /** Scanner binding. Null means "work it out from the transaction at verify
     *  time" — the coach who ran the session, or the gym's manager. Set
     *  explicitly when a credential is minted for one named person. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "authorized_scanner_user_id")
    private User authorizedScanner;

    /**
     * The signed-in device session that drew this code — set for rotating
     * passes (package and membership), null for session and class codes.
     *
     * <p>A QR image cannot tell a copy from the original, so a pass is made
     * worthless away from the app that drew it: each code lives thirty seconds,
     * each refresh revokes the one before, verification refuses it once this
     * session is signed out, revoked or expired, and only this session is ever
     * sent its image.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "auth_session_id")
    private com.example.fitlink.auth.model.AuthSession authSession;

    @Column(name = "single_use", nullable = false)
    @Builder.Default
    private Boolean singleUse = true;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    @Builder.Default
    private QrStatus status = QrStatus.ACTIVE;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "used_by_user_id")
    private User usedBy;

    /** Counts successful consumptions. Always 0 or 1 for a single-use
     *  credential; the point of keeping it is that a value above 1 there would
     *  be evidence the atomic guard failed, which is worth being able to see. */
    @Column(name = "use_count", nullable = false)
    @Builder.Default
    private Integer useCount = 0;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "revoked_reason", length = 200)
    private String revokedReason;

    /** The credential this one replaced, when it was regenerated. Keeps a
     *  reissue traceable instead of appearing from nowhere in the log. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rotated_from_id")
    private QrCredential rotatedFrom;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * What makes single-use actually single-use.
     *
     * <p>Two scans of the same photographed code, arriving together, both read
     * status=ACTIVE and both decide to consume it. Without a version column the
     * second write silently overwrites the first and the credential settles
     * twice. With one, the loser's UPDATE matches no row and Hibernate throws —
     * the request fails closed rather than paying out twice.
     */
    @Version
    @Column(nullable = false)
    private Integer version;

    /** Expiry is the clock's business, not a stored flag — see {@link QrStatus}. */
    public boolean isExpired() {
        return expiresAt != null && expiresAt.isBefore(LocalDateTime.now());
    }

    public boolean isLive() {
        return status == QrStatus.ACTIVE && !isExpired();
    }
}
