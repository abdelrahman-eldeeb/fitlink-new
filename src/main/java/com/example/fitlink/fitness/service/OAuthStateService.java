package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.OAuthState;
import com.example.fitlink.fitness.repository.OAuthStateRepository;
import com.example.fitlink.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Issues and redeems the OAuth `state` parameter for provider connects.
 *
 * Every provider uses this — it is the shared CSRF protection the
 * per-provider classes must not reimplement, and the reason a callback
 * can say whose connection it is without trusting the request.
 */
@Service
@RequiredArgsConstructor
public class OAuthStateService {

    /** Long enough that guessing is hopeless; 32 random bytes is the
     *  same strength the password-reset token uses. */
    private static final int STATE_BYTES = 32;

    /** An OAuth round trip is seconds of redirects. Ten minutes is
     *  generous room for a slow consent screen and no more — the window
     *  in which a captured state is useful should be about as long as
     *  the flow itself. */
    private static final int STATE_TTL_MINUTES = 10;

    private final OAuthStateRepository stateRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * @return the raw state value to put in the provider's authorize URL.
     *         Only its hash is persisted, so this is the only moment the
     *         value exists in full.
     */
    @Transactional
    public String issue(User user, FitnessProviderType provider) {
        byte[] raw = new byte[STATE_BYTES];
        secureRandom.nextBytes(raw);
        // URL-safe and unpadded: this travels as a query parameter.
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);

        stateRepository.save(OAuthState.builder()
                .stateHash(sha256Hex(state))
                .user(user)
                .provider(provider)
                .expiresAt(LocalDateTime.now().plusMinutes(STATE_TTL_MINUTES))
                .build());

        return state;
    }

    /**
     * Validates a callback's state and marks it spent. Every failure
     * mode is a ConflictException with a message the user can act on,
     * because all of them mean the same thing to them: start the connect
     * again.
     *
     * @return the id of the user whose flow this was — the callback's
     *         only trustworthy source for that, since anything in the
     *         query string is attacker-controllable. An id rather than
     *         the entity, because REQUIRES_NEW means the entity would
     *         come back detached from a committed inner transaction.
     */
    /**
     * Deletes states that expired longer than {@code retentionHours} ago.
     *
     * <p><b>Not</b> "everything past {@code expiresAt}", and the difference is
     * the whole reason this takes a parameter. {@link #consume} deliberately
     * looks up by hash without filtering on {@code expiresAt} or {@code usedAt},
     * so it can tell an expired state from a replayed one from a fabricated one
     * — three different answers when somebody reports a connect that failed. A
     * sweep at the expiry boundary would delete the row the moment it expired
     * and turn every "your link timed out, start again" into "that state does
     * not exist", which is the unhelpful answer and also the alarming one.
     *
     * <p>So expired rows are kept for a while first. The state is already
     * unusable — {@code consume} refuses it on {@code expiresAt} — this only
     * decides how long the diagnostic outlives the credential.
     *
     * @return how many rows were removed
     */
    @Transactional
    public int purgeExpired(int retentionHours) {
        return stateRepository.deleteExpiredBefore(
                LocalDateTime.now().minusHours(retentionHours));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long consume(String state, FitnessProviderType expectedProvider) {
        if (state == null || state.isBlank()) {
            throw new ConflictException(
                    "That connection link is no longer valid. Please try connecting again.");
        }

        OAuthState found = stateRepository.findByStateHash(sha256Hex(state))
                // Covers both a fabricated state and one whose row was
                // swept after expiry. Nothing distinguishes them to a
                // caller, and nothing should.
                .orElseThrow(() -> new ConflictException(
                        "That connection link is no longer valid. Please try connecting again."));

        if (found.getUsedAt() != null) {
            // Replay. The row is left as-is: marking it again would
            // overwrite when it was legitimately spent, which is the
            // more useful fact in a log.
            throw new ConflictException(
                    "That connection link has already been used. Please try connecting again.");
        }
        if (found.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ConflictException(
                    "That connection link expired. Please try connecting again.");
        }
        if (found.getProvider() != expectedProvider) {
            // A state minted for Strava arriving at the Fitbit callback.
            // Not reachable by accident.
            throw new ConflictException(
                    "That connection link does not match this provider. Please try again.");
        }

        /*
         * REQUIRES_NEW on this method is what makes single-use real.
         *
         * The caller runs inside its own transaction and does the token
         * exchange AFTER this returns. When that exchange fails — a bad
         * code, a provider outage — the caller's transaction rolls back,
         * and without a separate transaction here that rollback would
         * undo this very write. The state would go back to unused and
         * could be replayed indefinitely, which was exactly the
         * observed behaviour before this annotation: used_at stayed NULL
         * after a failed callback.
         *
         * Committing here means a state is spent the moment it is
         * presented, whatever happens next. A user whose exchange failed
         * starts a fresh connect, which is the correct cost.
         */
        found.setUsedAt(LocalDateTime.now());
        stateRepository.saveAndFlush(found);
        return found.getUser().getId();
    }

    /**
     * Whose connect a still-unused state belongs to, without spending it.
     * For {@code MockStravaProvider} only, which has no consent screen to
     * learn the user from and gives each FitLink account a stable mock
     * athlete. Nothing on the real path calls this.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Long> peekUserId(String state) {
        if (state == null || state.isBlank()) return java.util.Optional.empty();
        return stateRepository.findByStateHash(sha256Hex(state))
                .filter(s -> s.getUsedAt() == null)
                .map(s -> s.getUser().getId());
    }

    /** Hex SHA-256. The stored form; see the migration for why. */
    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is required of every JVM; unreachable in practice.
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
