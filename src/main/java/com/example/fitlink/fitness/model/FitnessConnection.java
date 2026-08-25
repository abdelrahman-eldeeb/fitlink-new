package com.example.fitlink.fitness.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * One user's live OAuth grant at one provider — the answer to "what may
 * FitLink read on their behalf, and until when?"
 *
 * Deliberately separate from OAuthAccount, which answers the unrelated
 * question of who someone is. This row holds credentials that expire,
 * need refreshing, and can be revoked by the user at the provider's end
 * without telling us; that lifecycle has nothing in common with a login
 * identity's.
 *
 * BOTH TOKEN FIELDS HOLD AES-GCM CIPHERTEXT, never anything readable —
 * see TokenCipher. Nothing in this entity is ever serialised to the
 * frontend: the client app is told a provider is connected and when, and
 * nothing else. The tokens do not leave the backend.
 */
@Entity
@Table(name = "fitness_connections")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FitnessConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FitnessProviderType provider;

    /** The user's id at the provider. Used to match inbound webhooks
     *  (Strava and Fitbit both push by athlete/user id) back to a row. */
    @Column(name = "provider_user_id", nullable = false, length = 128)
    private String providerUserId;

    /** AES-GCM ciphertext, base64. Never logged, never returned. */
    @Column(name = "access_token_encrypted", nullable = false, columnDefinition = "text")
    private String accessTokenEncrypted;

    /** AES-GCM ciphertext, base64. Never logged, never returned. */
    @Column(name = "refresh_token_encrypted", nullable = false, columnDefinition = "text")
    private String refreshTokenEncrypted;

    /** Checked before every outbound call; a near-expiry token is
     *  refreshed first rather than being allowed to fail the request. */
    @Column(name = "token_expires_at", nullable = false)
    private LocalDateTime tokenExpiresAt;

    /** Space-separated, as all three providers return them. Worth keeping
     *  because a user who granted narrower scopes than we asked for needs
     *  a different message than one who granted none. */
    @Column(length = 500)
    private String scopes;

    @Column(name = "connected_at", nullable = false)
    @Builder.Default
    private LocalDateTime connectedAt = LocalDateTime.now();

    /**
     * True once a refresh has been rejected — the user revoked access at
     * the provider, or the refresh token itself expired. The tokens are
     * still present but known-dead, which is why this is a flag and not
     * a null token: it lets the frontend say "reconnect Strava" instead
     * of some request failing for no visible reason.
     */
    @Column(name = "needs_reauth", nullable = false)
    @Builder.Default
    private Boolean needsReauth = false;

    @Column(name = "last_refresh_error_at")
    private LocalDateTime lastRefreshErrorAt;
}
