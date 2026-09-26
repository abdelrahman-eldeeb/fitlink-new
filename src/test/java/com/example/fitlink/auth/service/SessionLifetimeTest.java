package com.example.fitlink.auth.service;

import com.example.fitlink.auth.model.AuthSession;
import com.example.fitlink.auth.repository.AuthSessionRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A session has an end, and a dead session eventually stops being stored.
 *
 * <h2>The defect (HANDOFF §0.2c 2)</h2>
 * The 30-day expiry slid forward on every request with nothing above it, so a
 * token used at least once a month never expired — the sliding window had no
 * floor and "this credential is fourteen months old" was not a state anything
 * could reach, report or end. A stolen token that is being used is precisely
 * the token that keeps renewing itself.
 *
 * <p>Nothing was ever deleted either, so {@code auth_sessions} grew for the
 * life of the deployment.
 *
 * <h2>What the two halves are worth, separately</h2>
 * The cap is the security half — it is what actually ends a credential. The
 * sweep is housekeeping: those rows were already refused by
 * {@code AuthSession.isLive}, so deleting them makes nothing safer, it just
 * stops the table growing forever. Worth keeping straight, because a test suite
 * that treats them as one thing invites "we swept it, so it's handled".
 *
 * <p><b>Verified able to fail.</b> Removing the {@code hardExpiry} check in
 * {@code authenticate} fails {@code sessionPastAbsoluteCapIsRefused}; removing
 * the clamp on the slide fails {@code slideNeverPushesPastTheCap}. Both were
 * done once.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SessionLifetimeTest {

    private static final long TTL_DAYS = 30;
    private static final long ABSOLUTE_TTL_DAYS = 90;
    private static final String TOKEN = "a-token-value";

    @Mock private AuthSessionRepository sessionRepository;
    private AuthSessionService service;

    @BeforeEach
    void setUp() {
        service = new AuthSessionService(sessionRepository, new com.example.fitlink.common.realtime.LiveEventHub());
        ReflectionTestUtils.setField(service, "sessionTtlDays", TTL_DAYS);
        ReflectionTestUtils.setField(service, "sessionAbsoluteTtlDays", ABSOLUTE_TTL_DAYS);
    }

    /**
     * A session that has been used the whole time: issued long ago, and its
     * sliding expiry pushed forward as recently as the caller says. That is the
     * state the old code could never end.
     */
    private AuthSession usedSession(long issuedDaysAgo, long expiresInDays) {
        User user = User.builder()
                .id(3L).email("a@b.test").role(UserRole.CLIENT).status(UserStatus.ACTIVE)
                .build();
        return AuthSession.builder()
                .id(1L)
                .tokenHash(sha256Hex(TOKEN))
                .user(user)
                .issuedAt(LocalDateTime.now().minusDays(issuedDaysAgo))
                .expiresAt(LocalDateTime.now().plusDays(expiresInDays))
                .lastUsedAt(LocalDateTime.now().minusDays(2))
                .build();
    }

    private void stored(AuthSession session) {
        when(sessionRepository.findByTokenHash(sha256Hex(TOKEN)))
                .thenReturn(Optional.of(session));
    }

    @Test
    @DisplayName("THE ONE THAT MATTERS: a session kept alive for a year is refused anyway")
    void sessionPastAbsoluteCapIsRefused() {
        // Issued 100 days ago and still sliding — isLive() says yes, because
        // expiresAt is a month out. The cap is the only thing that says no.
        AuthSession session = usedSession(100, 30);
        assertThat(session.isLive()).as("the row itself still looks live").isTrue();
        stored(session);

        assertThat(service.authenticate(TOKEN))
                .as("past 90 days from issue, however much it was used")
                .isEmpty();
        verify(sessionRepository, never()).save(session);
    }

    @Test
    @DisplayName("a session inside the cap still authenticates")
    void sessionInsideCapAuthenticates() {
        stored(usedSession(10, 30));

        assertThat(service.authenticate(TOKEN))
                .hasValueSatisfying(u -> assertThat(u.userId()).isEqualTo(3L));
    }

    @Test
    @DisplayName("the slide never writes an expiry past the cap")
    void slideNeverPushesPastTheCap() {
        // 80 days in: a 30-day slide would land at day 110, twenty days past a
        // cap the session will not survive — an expiry date the user can read
        // on their own device and that is not true.
        AuthSession session = usedSession(80, 5);
        stored(session);

        assertThat(service.authenticate(TOKEN)).isPresent();

        LocalDateTime cap = session.getIssuedAt().plusDays(ABSOLUTE_TTL_DAYS);
        assertThat(session.getExpiresAt())
                .as("clamped to the cap rather than pushed 20 days beyond it")
                .isEqualTo(cap);
    }

    @Test
    @DisplayName("a fresh session slides the full window, unclamped")
    void freshSessionSlidesFully() {
        AuthSession session = usedSession(1, 20);
        stored(session);

        assertThat(service.authenticate(TOKEN)).isPresent();
        assertThat(session.getExpiresAt())
                .as("nowhere near the cap, so the ordinary 30 days applies")
                .isAfter(LocalDateTime.now().plusDays(TTL_DAYS - 1));
    }

    @Test
    @DisplayName("the purge asks for sessions dead before the retention cutoff, not merely dead")
    void purgeUsesRetentionCutoff() {
        when(sessionRepository.deleteDeadBefore(org.mockito.ArgumentMatchers.any()))
                .thenReturn(4);

        assertThat(service.purgeDeadSessions(30)).isEqualTo(4);

        org.mockito.ArgumentCaptor<LocalDateTime> cutoff =
                org.mockito.ArgumentCaptor.forClass(LocalDateTime.class);
        verify(sessionRepository).deleteDeadBefore(cutoff.capture());
        assertThat(cutoff.getValue())
                .as("30 days back, so a session that died yesterday is still explainable")
                .isBefore(LocalDateTime.now().minusDays(29))
                .isAfter(LocalDateTime.now().minusDays(31));
    }

    private static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
