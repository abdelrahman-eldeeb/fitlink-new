package com.example.fitlink.auth.service;

import com.example.fitlink.auth.model.AuthSession;
import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.repository.AuthSessionRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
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
import java.util.Set;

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
     * The longest a session may live no matter how much it is used.
     *
     * <p>HANDOFF §0.2c 2. Without this the 30-day expiry below slides forward
     * on every request, so a token used at least once a month never expires —
     * the sliding window has no floor, and "this credential is 14 months old"
     * was not a state anything could reach or report. A stolen token that is
     * being used is exactly the token that keeps renewing itself.
     *
     * <p>90 days is the compromise this codebase can defend: long enough that a
     * normal user is never signed out mid-use, short enough that a credential
     * has a stated end. It is measured from {@code issuedAt}, so it cannot be
     * pushed back by activity — that is the whole point of it.
     */
    @Value("${fitlink.auth.session-absolute-ttl-days:90}")
    private long sessionAbsoluteTtlDays;

    /**
     * Only slide the expiry when it has actually moved on by a day.
     *
     * <p>Without this every single request writes to {@code auth_sessions},
     * turning a read-mostly table into the busiest write in the system for no
     * benefit — the difference between expiring in 30 days and 29 days 23 hours
     * matters to nobody.
     */
    private static final long SLIDE_AFTER_HOURS = 24;

    /**
     * The suspended accounts that still sign in. A coach or gym keeps the QR
     * scanner so their clients' existing packages and memberships can still be
     * used (owner decision 2026-09-19); all three may appeal their suspension
     * (2026-09-20), so a client signs in too. Their principal is marked
     * suspended, and SecurityConfig holds it to {@code SuspendedAccountAccess}'s
     * short list for its role. A suspended admin is refused here, as before.
     */
    private static final Set<UserRole> SIGNED_IN_WHILE_SUSPENDED =
            Set.of(UserRole.CLIENT, UserRole.COACH, UserRole.GYM_MANAGER);

    private final AuthSessionRepository sessionRepository;
    /** A revoked session's live event stream closes with it. */
    private final com.example.fitlink.common.realtime.LiveEventHub liveEventHub;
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
     * expired, suspended admin — and says nothing about which. A caller that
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
        boolean suspended = user.getStatus() == UserStatus.SUSPENDED;
        if (suspended && !SIGNED_IN_WHILE_SUSPENDED.contains(user.getRole())) {
            // Belt and braces: the suspension cascade already revokes sessions,
            // but a status check here means a suspension applied by any route —
            // including straight SQL — is still enforced.
            return Optional.empty();
        }

        LocalDateTime now = LocalDateTime.now();

        /*
         * The absolute cap, checked before the slide rather than after: a
         * session past it is refused now, not renewed and refused later. It is
         * measured from issuedAt so that using a session cannot postpone it,
         * which is the difference between a maximum lifetime and a longer
         * sliding window.
         *
         * isLive() is left alone on purpose — it answers "is this row live"
         * from the row's own columns, and every other caller (the session list,
         * revocation) means exactly that. The cap is a policy this service
         * applies on the way in.
         */
        LocalDateTime hardExpiry = session.getIssuedAt().plusDays(sessionAbsoluteTtlDays);
        if (!now.isBefore(hardExpiry)) return Optional.empty();

        if (session.getLastUsedAt() == null
                || session.getLastUsedAt().isBefore(now.minusHours(SLIDE_AFTER_HOURS))) {
            session.setLastUsedAt(now);
            // Never slide past the cap: an expiresAt beyond it would be a date
            // the session is not actually honoured until, and "expires
            // 2027-04-02" on a session that stops working in March is a lie the
            // user reads on their own device.
            LocalDateTime slid = now.plusDays(sessionTtlDays);
            session.setExpiresAt(slid.isBefore(hardExpiry) ? slid : hardExpiry);
            sessionRepository.save(session);
        }

        return Optional.of(new AuthenticatedUser(
                user.getId(), user.getEmail(), user.getRole(), session.getId(), suspended));
    }

    /**
     * Deletes sessions that died more than {@code retentionDays} ago.
     *
     * <p>HANDOFF §0.2c 2: nothing ever removed a row from {@code auth_sessions},
     * so the table grew for the life of the deployment and every credential the
     * system had ever issued stayed in it. Expiry was always enforced from the
     * clock — {@link AuthSession#isLive} — so these rows were never honoured;
     * they were simply never cleared.
     *
     * <p>Retention rather than deletion at the boundary: a dead session is the
     * evidence behind "was I signed out, or did my account get suspended", and
     * {@code revokedReason} is the only place that answer is written down.
     *
     * @return how many rows were removed
     */
    @Transactional
    public int purgeDeadSessions(int retentionDays) {
        return sessionRepository.deleteDeadBefore(
                LocalDateTime.now().minusDays(retentionDays));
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
        liveEventHub.closeSession(sessionId);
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
        int revoked = sessionRepository.revokeAllForUser(userId, LocalDateTime.now(), reason);
        liveEventHub.closeUser(userId);
        return revoked;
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
