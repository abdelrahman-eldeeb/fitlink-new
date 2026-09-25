package com.example.fitlink.qr.service;

import com.example.fitlink.auth.model.AuthSession;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService.Issued;
import com.example.fitlink.user.model.ClientProfile;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Package and membership passes: until the package or membership ends, but
 * worthless anywhere except the signed-in device that drew them.
 *
 * <h2>The rule (owner decision, 2026-09-12)</h2>
 * A QR image cannot tell a copy from the original, so the defence is to make
 * every copy short-lived and tied to a place. Each code lives thirty seconds;
 * every refresh revokes the last; each is bound to the auth session that
 * minted it and refused once that session is signed out, revoked or expired.
 * A screenshot sent anywhere is dead within thirty seconds — at once if the
 * holder signs out.
 *
 * <h2>What "run out" means</h2>
 * A live code for a package that has ended, or a session-count package with no
 * sessions left, is refused as EXPIRED — the code is fine, what it grants is
 * not. Sessions reserved by upcoming bookings are checked where a session is
 * actually taken, in settlement (see QrPackageSettlementTest).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrDevicePassTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private static final Long HOLDER = 31L;
    private static final Long COACH_USER = 11L;
    private static final Long GYM_MANAGER = 51L;

    @Mock private QrCredentialRepository credentialRepository;
    @Mock private TokenCipher tokenCipher;

    private QrTokenService tokenService;
    private QrCredentialService service;

    @BeforeEach
    void setUp() {
        tokenService = new QrTokenService(KEY);
        tokenService.init();
        service = new QrCredentialService(credentialRepository, tokenService, tokenCipher);
        ReflectionTestUtils.setField(service, "passTtlSeconds", 30L);
        when(tokenCipher.encrypt(anyString())).thenReturn("encrypted");
        when(credentialRepository.saveAndFlush(any(QrCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static AuthSession device() {
        return AuthSession.builder().id(900L)
                .issuedAt(LocalDateTime.now().minusHours(1))
                .expiresAt(LocalDateTime.now().plusDays(1)).build();
    }

    private static ClientProfile client() {
        return ClientProfile.builder().id(2L).user(User.builder().id(HOLDER).build()).build();
    }

    private static ClientPackage sessionCountPackage() {
        CoachProfile coach = CoachProfile.builder().id(1L)
                .user(User.builder().id(COACH_USER).build()).build();
        return ClientPackage.builder().id(61L).client(client()).coach(coach)
                .sessionsRemaining(3)
                .paymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED).build();
    }

    private static ClientMembership membership() {
        Gym gym = Gym.builder().id(5L).manager(User.builder().id(GYM_MANAGER).build()).build();
        return ClientMembership.builder().id(41L).client(client()).gym(gym)
                .startsAt(LocalDateTime.now().minusDays(3))
                .expiresAt(LocalDateTime.now().plusDays(27))
                .paymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED).build();
    }

    private QrScanOutcome scan(Issued issued, Long scanner) {
        when(credentialRepository.findByTokenHash(tokenService.hash(issued.rawToken())))
                .thenReturn(Optional.of(issued.credential()));
        return service.verify(issued.rawToken(), scanner).outcome();
    }

    @Nested
    @DisplayName("a pass is drawn on one device, thirty seconds at a time")
    class Drawing {

        @Test
        @DisplayName("a package pass lives thirty seconds and is bound to the session that asked")
        void packagePassIsShortLivedAndBound() {
            AuthSession device = device();
            Issued issued = service.issuePackagePass(sessionCountPackage(), device);

            assertThat(issued.credential().getAuthSession()).isSameAs(device);
            assertThat(issued.credential().getExpiresAt())
                    .isAfter(LocalDateTime.now().plusSeconds(25))
                    .isBefore(LocalDateTime.now().plusSeconds(31));
            assertThat(scan(issued, COACH_USER)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("COPY: the code a screenshot caught is refused once the app has drawn the next")
        void aRotatedAwayCodeIsDead() {
            ClientPackage pkg = sessionCountPackage();
            AuthSession device = device();
            Issued first = service.issuePackagePass(pkg, device);
            when(credentialRepository.findActiveByClientPackageId(pkg.getId()))
                    .thenReturn(Optional.of(first.credential()));

            Issued second = service.issuePackagePass(pkg, device);

            assertThat(scan(first, COACH_USER)).isEqualTo(QrScanOutcome.REVOKED);
            assertThat(scan(second, COACH_USER)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("a membership entry pass is bound the same way")
        void membershipPassIsBound() {
            AuthSession device = device();
            Issued issued = service.issueMembershipEntry(membership(), device);

            assertThat(issued.credential().getAuthSession()).isSameAs(device);
            assertThat(scan(issued, GYM_MANAGER)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("a historical unconfirmed cash package still draws an ordinary pass — no scan confirms cash any more")
        void pendingCashPackageDrawsAnOrdinaryPass() {
            ClientPackage pkg = sessionCountPackage();
            pkg.setPaymentConfirmationStatus(PaymentConfirmationStatus.PENDING);

            Issued issued = service.issuePackagePass(pkg, device());

            assertThat(issued.credential().getSettlementMode()).isEqualTo(QrSettlementMode.RELEASE_HELD);
        }
    }

    @Nested
    @DisplayName("away from its device, a pass is worthless")
    class DeviceBinding {

        @Test
        @DisplayName("SIGN OUT: the moment the device signs out, its pass is refused")
        void signingOutKillsThePass() {
            AuthSession device = device();
            Issued issued = service.issuePackagePass(sessionCountPackage(), device);
            device.setRevokedAt(LocalDateTime.now());

            assertThat(scan(issued, COACH_USER)).isEqualTo(QrScanOutcome.REVOKED);
        }

        @Test
        @DisplayName("an expired device session kills the pass too")
        void expiredSessionKillsThePass() {
            AuthSession device = device();
            Issued issued = service.issueMembershipEntry(membership(), device);
            device.setExpiresAt(LocalDateTime.now().minusMinutes(1));

            assertThat(scan(issued, GYM_MANAGER)).isEqualTo(QrScanOutcome.REVOKED);
        }

        @Test
        @DisplayName("a pass bound to no session is refused, never read as unbound-so-fine")
        void unboundPassIsRefused() {
            Issued issued = service.issuePackagePass(sessionCountPackage(), device());
            issued.credential().setAuthSession(null);

            assertThat(scan(issued, COACH_USER)).isEqualTo(QrScanOutcome.REVOKED);
        }

        @Test
        @DisplayName("session and class codes are not device-bound — they live until the session ends")
        void sessionCodesAreNotBound() {
            QrCredential sessionCode = QrCredential.builder()
                    .purpose(QrPurpose.SESSION).booking(Booking.builder().id(1L).build()).build();

            assertThat(QrCredentialService.deviceBindingBroken(sessionCode)).isFalse();
        }
    }

    @Nested
    @DisplayName("a live pass for something that has run out")
    class RunOut {

        @Test
        @DisplayName("a session-count package with no sessions left is refused")
        void noSessionsLeft() {
            ClientPackage pkg = sessionCountPackage();
            Issued issued = service.issuePackagePass(pkg, device());
            pkg.setSessionsRemaining(0);

            assertThat(scan(issued, COACH_USER)).isEqualTo(QrScanOutcome.EXPIRED);
        }

        @Test
        @DisplayName("an expired time-based package is refused")
        void expiredPackage() {
            ClientPackage pkg = sessionCountPackage();
            pkg.setSessionsRemaining(null);
            pkg.setExpiresAt(LocalDateTime.now().plusDays(1));
            Issued issued = service.issuePackagePass(pkg, device());
            pkg.setExpiresAt(LocalDateTime.now().minusMinutes(1));

            assertThat(scan(issued, COACH_USER)).isEqualTo(QrScanOutcome.EXPIRED);
        }

        @Test
        @DisplayName("an expired membership is refused")
        void expiredMembership() {
            ClientMembership membership = membership();
            Issued issued = service.issueMembershipEntry(membership, device());
            membership.setExpiresAt(LocalDateTime.now().minusMinutes(1));

            assertThat(scan(issued, GYM_MANAGER)).isEqualTo(QrScanOutcome.EXPIRED);
        }
    }

    @Test
    @DisplayName("an admin cannot regenerate a rotating pass: it would be bound to no device")
    void regenerateRefusesRotatingPasses() {
        Issued issued = service.issuePackagePass(sessionCountPackage(), device());
        UUID publicId = issued.credential().getPublicId();
        when(credentialRepository.findByPublicId(publicId)).thenReturn(Optional.of(issued.credential()));

        assertThatThrownBy(() -> service.regenerate(publicId)).isInstanceOf(ConflictException.class);
        assertThat(issued.credential().getStatus()).isEqualTo(QrStatus.ACTIVE);
    }
}
