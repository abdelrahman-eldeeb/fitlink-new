package com.example.fitlink.fitness.model;

import com.example.fitlink.user.model.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One in-flight provider OAuth handshake: "this user started a Strava
 * connect, and the callback carrying this state belongs to it."
 *
 * See phase_ag_oauth_states.sql for why this is a table rather than a
 * signed stateless token — single-use is the property that matters, and
 * that needs somewhere to remember what has been spent.
 */
@Entity
@Table(name = "oauth_states")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OAuthState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** SHA-256 hex of the state value. The value itself is never stored —
     *  we only ever need to recognise one, never to reproduce it. */
    @Column(name = "state_hash", nullable = false, length = 64)
    private String stateHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Binds the state to one provider, so a state issued for Strava
     *  cannot be redeemed at the Fitbit callback. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FitnessProviderType provider;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** Null until redeemed; set rather than deleted so a replay is
     *  distinguishable from a state that never existed. */
    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
