package com.example.fitlink.user.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A verified third-party identity attached to a FitLink account: "this
 * Google account belongs to this user." Created only after the provider's
 * token has been verified server-side — never from a client-supplied
 * profile.
 *
 * REPLACES {@link User#getGoogleId()}, which is kept in sync during the
 * transition but is no longer the source of truth. The old column held
 * whatever string the frontend sent, which in practice was a
 * locally-generated device id ("dev-<uuid>"), not a Google identity at
 * all — so anyone who learned that string could log in as that user.
 * This table only ever holds an id that came back from Google's own
 * verifier.
 *
 * WHY providerUserId AND NOT email IS THE KEY. Google's `sub` claim is
 * immutable for the life of the account; the address on it is not.
 * Keying on email would mean a user who changes their Gmail address
 * loses their FitLink account, and — worse — that whoever is later
 * issued that released address inherits it.
 */
@Entity
@Table(name = "oauth_accounts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OAuthAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OAuthProvider provider;

    /** Google's `sub` claim — stable, immutable, and the only safe key. */
    @Column(name = "provider_user_id", nullable = false, length = 128)
    private String providerUserId;

    /**
     * The address as the provider verified it at link time. Support
     * context only ("which Google account is this?"); never a lookup
     * key, and never trusted over {@link User#getEmail()}.
     */
    @Column(length = 255)
    private String email;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
