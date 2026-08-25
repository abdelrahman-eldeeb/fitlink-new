package com.example.fitlink.auth.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One signed-in session.
 *
 * <p>Server-side rather than a self-contained JWT because this application
 * suspends accounts, and a credential that cannot be taken back makes that
 * meaningless — a JWT stays valid until it expires however loudly the database
 * disagrees. A session is a row: revoking is an UPDATE, and it bites on the
 * very next request.
 *
 * <p>The bearer token is never stored. Only its SHA-256 is here, so a database
 * dump is a list of hashes rather than a set of working logins.
 */
@Entity
@Table(name = "auth_sessions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AuthSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @CreationTimestamp
    @Column(name = "issued_at", updatable = false)
    private LocalDateTime issuedAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "revoked_reason", length = 200)
    private String revokedReason;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    /** Live means unrevoked and unexpired. Expiry is read off the clock rather
     *  than a stored flag, so a session is never briefly honoured because no
     *  sweeper has got round to it yet. */
    public boolean isLive() {
        return revokedAt == null && expiresAt != null && expiresAt.isAfter(LocalDateTime.now());
    }
}
