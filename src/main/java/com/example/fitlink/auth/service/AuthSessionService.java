package com.example.fitlink.auth.service;

import com.example.fitlink.auth.model.AuthSession;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.repository.AuthSessionRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Issues, authenticates and revokes sessions.
 *
 * <p>Follows the same shape as {@code OAuthStateService} and the QR credential
 * service, deliberately: 32 bytes of CSPRNG, stored only as a SHA-256, looked
 * up by hash, never logged. A token is generated once and returned once; after
 * that the server can recognise it but not reproduce it.
 */
@Service
@RequiredArgsConstructor
public class AuthSessionService {

    /** 256 bits. Session tokens are bearer credentials — anyone holding one is
     *  the user — so guessing one must be hopeless rather than merely hard. */
    private static final int TOKEN_BYTES = 32;

    /** How long a session lives without being used. */
    @Value("${fitlink.auth.session-ttl-days:30}")
    private long sessionTtlDays;

    /**
     * Only slide the expiry when it has actually moved on by a day.
     *
     * <p>Without this every single request writes to {@code auth_sessions},
     * turning a read-mostly table into the busiest write in the system for no
     * benefit — the difference between expiring in 30 days and 29 days 23 hours
     * matters to nobody.
     */
    private static final long SLIDE_AFTER_HOURS = 24;

    private final AuthSessionRepository sessionRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    /** A new session and the one and only copy of its token. */
    public record IssuedSession(String token, LocalDateTime expiresAt) {}

    @Transactional
    public IssuedSession issue(User user, String userAgent, String clientIp) {
        byte[] raw = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(sessionTtlDays);

        sessionRepository.save(AuthSession.builder()
                .tokenHash(sha256Hex(token))
                .user(user)
                .expiresAt(expiresAt)
                .lastUsedAt(LocalDateTime.now())
                .userAgent(truncate(userAgent, 300))
                .clientIp(truncate(clientIp, 64))
                .build());

        return new IssuedSession(token, expiresAt);
    }

    /**
     * Turns a bearer token into a principal, or nothing.
     *
     * <p>Returns empty for every failure — no token, unknown token, revoked,
     * expired, suspended account — and says nothing about which. A caller that
     * could tell those apart could use this to work out which tokens exist.
     *
     * <p>The account's status is re-read on every request rather than baked into
     * the session at login. That is what makes suspension immediate: a user
     * suspended a second ago stops being able to do anything on their next
     * call, without anyone having to hunt down their sessions first.
     *
     * <p>Its own transaction, so the sliding-expiry write survives whatever the
     * request being authenticated goes on to do.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<AuthenticatedUser> authenticate(String token) {
        if (token == null || token.isBlank() || token.length() > 200) return Optional.empty();

        Optional<AuthSession> found = sessionRepository.findByTokenHash(sha256Hex(token));
        if (found.isEmpty()) return Optional.empty();

        AuthSession session = found.get();
        if (!session.isLive()) return Optional.empty();

        User user = session.getUser();
        if (user.getStatus() == UserStatus.SUSPENDED) {
            // Belt and braces: the suspension cascade already revokes sessions,
            // but a status check here means a suspension applied by any route —
            // including straight SQL — is still enforced.
            return Optional.empty();
        }

        LocalDateTime now = LocalDateTime.now();
        if (session.getLastUsedAt() == null
                || session.getLastUsedAt().isBefore(now.minusHours(SLIDE_AFTER_HOURS))) {
            session.setLastUsedAt(now);
            session.setExpiresAt(now.plusDays(sessionTtlDays));
            sessionRepository.save(session);
        }

        return Optional.of(new AuthenticatedUser(
                user.getId(), user.getEmail(), user.getRole(), session.getId()));
    }

    /** Signing out — this device only. */
    @Transactional
    public void revoke(Long sessionId, String reason) {
        sessionRepository.findById(sessionId).ifPresent(s -> {
            if (s.getRevokedAt() != null) return;
            s.setRevokedAt(LocalDateTime.now());
            s.setRevokedReason(reason);
            sessionRepository.save(s);
        });
    }

    /**
     * Signing out everywhere.
     *
     * <p>Called on suspension and on password change. A password reset that
     * leaves the thief's session alive has not locked anybody out of anything,
     * which is the failure mode this exists to prevent.
     */
    @Transactional
    public int revokeAllForUser(Long userId, String reason) {
        return sessionRepository.revokeAllForUser(userId, LocalDateTime.now(), reason);
    }

    @Transactional(readOnly = true)
    public List<AuthSession> liveSessionsFor(Long userId) {
        return sessionRepository.findLiveForUser(userId, LocalDateTime.now());
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
