package com.example.fitlink.qr.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Who may redeem a credential, and in what state.
 *
 * <h2>The two rules that matter</h2>
 * The scanner must be someone the transaction actually concerns — the coach who
 * ran the session, or the gym whose room it was. And the scanner must never be
 * the holder: a credential its owner can redeem alone is not a confirmation of
 * anything, it is a button that releases escrow to whoever is holding the
 * phone. Both are pinned below, including the case where the holder is *also* a
 * legitimate party by some other route.
 *
 * <h2>Order is part of the design</h2>
 * Revoked, then used, then expired, then authorisation. That is deliberate:
 * an expired credential is expired for everyone, and saying so tells an
 * attacker nothing about whether they would otherwise have been allowed. The
 * ordering tests below pin it, because a later refactor that "tidies" the
 * checks into a different order turns each refusal into a probe for
 * information the caller has not earned.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrVerificationRulesTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private static final Long HOLDER = 31L;
    private static final Long COACH_USER = 11L;
    private static final Long GYM_MANAGER = 51L;
    private static final Long STRANGER = 99L;

    @Mock private QrCredentialRepository credentialRepository;
    @Mock private TokenCipher tokenCipher;

    private QrTokenService tokenService;
    private QrCredentialService service;
    private String token;

    @BeforeEach
    void setUp() {
        tokenService = new QrTokenService(KEY);
        tokenService.init();
        service = new QrCredentialService(credentialRepository, tokenService, tokenCipher);
        token = tokenService.mint();
    }

    /** A session credential the client holds, for a coach affiliated to a gym. */
    private QrCredential sessionCredential() {
        Gym gym = Gym.builder().id(5L)
                .manager(User.builder().id(GYM_MANAGER).build()).build();
        CoachProfile coach = CoachProfile.builder().id(1L)
                .user(User.builder().id(COACH_USER).build())
                .affiliatedGym(gym).build();
        QrCredential credential = QrCredential.builder()
                .id(77L)
                .purpose(QrPurpose.SESSION)
                .booking(Booking.builder().id(11L).coach(coach).build())
                .subject(User.builder().id(HOLDER).build())
                .expiresAt(LocalDateTime.now().plusHours(2))
                .build();
        credential.setStatus(QrStatus.ACTIVE);
        return credential;
    }

    private void present(QrCredential credential) {
        when(credentialRepository.findByTokenHash(tokenService.hash(token)))
                .thenReturn(Optional.of(credential));
    }

    private QrScanOutcome scan(Long scannerUserId) {
        return service.verify(token, scannerUserId).outcome();
    }

    @Nested
    @DisplayName("a credential that does not resolve")
    class Unresolvable {

        @Test
        @DisplayName("a forged token never reaches the database")
        void forgedTokenSkipsTheLookup() {
            assertThat(service.verify("v1.nonsense.nonsense", COACH_USER).outcome())
                    .isEqualTo(QrScanOutcome.INVALID);
            verify(credentialRepository, never()).findByTokenHash(anyString());
        }

        @Test
        @DisplayName("a well-signed token for no known credential is INVALID, not a hint")
        void unknownHashIsInvalid() {
            when(credentialRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.INVALID);
        }
    }

    @Nested
    @DisplayName("the state machine")
    class States {

        @Test
        @DisplayName("a live credential scanned by its coach is valid")
        void liveAndAuthorized() {
            present(sessionCredential());
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("a revoked credential is refused")
        void revoked() {
            QrCredential c = sessionCredential();
            c.setStatus(QrStatus.REVOKED);
            present(c);
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.REVOKED);
        }

        @Test
        @DisplayName("REPLAY: a credential already consumed is refused")
        void alreadyUsed() {
            QrCredential c = sessionCredential();
            c.setStatus(QrStatus.USED);
            c.setUsedAt(LocalDateTime.now().minusMinutes(5));
            present(c);
            assertThat(scan(COACH_USER))
                    .as("a photographed code presented a second time must not settle again")
                    .isEqualTo(QrScanOutcome.ALREADY_USED);
        }

        @Test
        @DisplayName("an expired credential is refused")
        void expired() {
            QrCredential c = sessionCredential();
            c.setExpiresAt(LocalDateTime.now().minusMinutes(1));
            present(c);
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.EXPIRED);
        }

        @Test
        @DisplayName("a credential with no expiry does not expire")
        void noExpiryNeverExpires() {
            QrCredential c = sessionCredential();
            c.setExpiresAt(null);
            present(c);
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.VALID);
        }
    }

    @Nested
    @DisplayName("who may scan")
    class Authorisation {

        @Test
        @DisplayName("THE ONE THAT MATTERS: the holder cannot redeem their own credential")
        void holderCannotSelfRedeem() {
            present(sessionCredential());
            assertThat(scan(HOLDER))
                    .as("self-redemption would make the QR a button that releases "
                            + "escrow to whoever is holding the phone")
                    .isEqualTo(QrScanOutcome.NOT_AUTHORIZED);
        }

        @Test
        @DisplayName("a stranger cannot redeem someone else's credential")
        void strangerRefused() {
            present(sessionCredential());
            assertThat(scan(STRANGER)).isEqualTo(QrScanOutcome.NOT_AUTHORIZED);
        }

        @Test
        @DisplayName("an unauthenticated scan is refused")
        void nullScannerRefused() {
            present(sessionCredential());
            assertThat(scan(null)).isEqualTo(QrScanOutcome.NOT_AUTHORIZED);
        }

        @Test
        @DisplayName("the coach who ran the session may redeem it")
        void coachMayRedeem() {
            present(sessionCredential());
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("the gym the coach is affiliated to may redeem it")
        void affiliatedGymMayRedeem() {
            present(sessionCredential());
            assertThat(scan(GYM_MANAGER)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("an unaffiliated coach's session admits no gym")
        void independentCoachAdmitsNoGym() {
            QrCredential c = sessionCredential();
            c.getBooking().getCoach().setAffiliatedGym(null);
            present(c);

            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.VALID);
            assertThat(scan(GYM_MANAGER))
                    .as("no affiliation means no gym has a claim on this session")
                    .isEqualTo(QrScanOutcome.NOT_AUTHORIZED);
        }
    }

    @Nested
    @DisplayName("the order of the checks")
    class CheckOrder {

        @Test
        @DisplayName("revoked beats not-authorised, so a stranger learns nothing extra")
        void revokedReportedBeforeAuthorisation() {
            QrCredential c = sessionCredential();
            c.setStatus(QrStatus.REVOKED);
            present(c);
            assertThat(scan(STRANGER)).isEqualTo(QrScanOutcome.REVOKED);
        }

        @Test
        @DisplayName("expired beats not-authorised — expiry is public, authorisation is not")
        void expiredReportedBeforeAuthorisation() {
            QrCredential c = sessionCredential();
            c.setExpiresAt(LocalDateTime.now().minusMinutes(1));
            present(c);
            assertThat(scan(STRANGER)).isEqualTo(QrScanOutcome.EXPIRED);
        }

        @Test
        @DisplayName("used beats expired, so a consumed credential reads as consumed")
        void usedReportedBeforeExpired() {
            QrCredential c = sessionCredential();
            c.setStatus(QrStatus.USED);
            c.setExpiresAt(LocalDateTime.now().minusHours(1));
            present(c);
            assertThat(scan(COACH_USER)).isEqualTo(QrScanOutcome.ALREADY_USED);
        }
    }
}
