package com.example.fitlink.qr.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService.Issued;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * How long a session or class code lives, and that it settles once.
 *
 * <h2>The rule (owner decision, 2026-09-12)</h2>
 * A session's or class's code works from purchase until that session or class
 * ends, and stops the moment it ends whether or not it was scanned. One scan
 * spends it. Before this every settlement code died fifteen minutes after
 * purchase, so a session booked for next week arrived with a dead code and
 * nothing let the client get another.
 *
 * <h2>What the longer life exposed</h2>
 * Fifteen minutes had been hiding two holes. A cancelled booking kept a working
 * code — nothing on the cancel paths revokes it — and an admin regenerating a
 * spent code minted a second one that scanned and settled again. Both are
 * pinned here, along with the reused class-registration row that would
 * otherwise collide with its own still-live code.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrCredentialLifetimeTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private static final Long HOLDER = 31L;
    private static final Long COACH_USER = 11L;

    @Mock private QrCredentialRepository credentialRepository;
    @Mock private TokenCipher tokenCipher;

    private QrTokenService tokenService;
    private QrCredentialService service;

    @BeforeEach
    void setUp() {
        tokenService = new QrTokenService(KEY);
        tokenService.init();
        service = new QrCredentialService(credentialRepository, tokenService, tokenCipher);
        when(tokenCipher.encrypt(anyString())).thenReturn("encrypted");
        when(credentialRepository.saveAndFlush(any(QrCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static CoachProfile coach() {
        return CoachProfile.builder().id(1L).user(User.builder().id(COACH_USER).build()).build();
    }

    private static ClientProfile client() {
        return ClientProfile.builder().id(2L).user(User.builder().id(HOLDER).build()).build();
    }

    private static Booking booking(LocalDateTime end) {
        return Booking.builder().id(11L).coach(coach()).client(client())
                .scheduledStart(end.minusHours(1)).scheduledEnd(end).build();
    }

    private static ClassRegistration registration(LocalDate date) {
        ClassSchedule schedule = ClassSchedule.builder().id(7L).classDate(date)
                .startTime(LocalTime.of(18, 30)).endTime(LocalTime.of(19, 30))
                .coachProfile(coach()).build();
        return ClassRegistration.builder().id(21L).classSchedule(schedule).client(client()).build();
    }

    /** Presents an issued code to the verifier, as the coach scanning it. */
    private QrScanOutcome scan(Issued issued) {
        when(credentialRepository.findByTokenHash(tokenService.hash(issued.rawToken())))
                .thenReturn(Optional.of(issued.credential()));
        return service.verify(issued.rawToken(), COACH_USER).outcome();
    }

    @Nested
    @DisplayName("a code lives until its session or class ends")
    class Lifetime {

        @Test
        @DisplayName("a session three days away keeps a working code until it ends")
        void sessionCodeLivesUntilTheSessionEnds() {
            LocalDateTime end = LocalDateTime.now().plusDays(3).withNano(0);
            Issued issued = service.issueForBooking(booking(end), QrSettlementMode.RELEASE_HELD);

            assertThat(issued.credential().getExpiresAt()).isEqualTo(end);
            assertThat(scan(issued)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("once the session has ended the code is refused, never scanned or not")
        void sessionCodeDiesWhenTheSessionEnds() {
            Issued issued = service.issueForBooking(
                    booking(LocalDateTime.now().minusMinutes(1)), QrSettlementMode.CONFIRM_CASH);

            assertThat(scan(issued)).isEqualTo(QrScanOutcome.EXPIRED);
        }

        @Test
        @DisplayName("a class place's code lives until the class's end time on its date")
        void classCodeLivesUntilTheClassEnds() {
            LocalDate date = LocalDate.now().plusDays(2);
            Issued issued = service.issueForClass(registration(date), QrSettlementMode.RELEASE_HELD);

            assertThat(issued.credential().getExpiresAt()).isEqualTo(date.atTime(19, 30));
            assertThat(scan(issued)).isEqualTo(QrScanOutcome.VALID);
        }

        @Test
        @DisplayName("once the class has ended its code is refused")
        void classCodeDiesWhenTheClassEnds() {
            Issued issued = service.issueForClass(
                    registration(LocalDate.now().minusDays(1)), QrSettlementMode.RELEASE_HELD);

            assertThat(scan(issued)).isEqualTo(QrScanOutcome.EXPIRED);
        }
    }

    @Nested
    @DisplayName("one scan, then never again")
    class SettlesOnce {

        @Test
        @DisplayName("a session code scanned once is refused the second time")
        void scannedSessionCodeIsRefusedAgain() {
            Issued issued = service.issueForBooking(
                    booking(LocalDateTime.now().plusDays(1)), QrSettlementMode.RELEASE_HELD);

            assertThat(scan(issued)).isEqualTo(QrScanOutcome.VALID);
            assertThat(service.consume(issued.credential(), User.builder().id(COACH_USER).build())).isTrue();
            assertThat(scan(issued)).isEqualTo(QrScanOutcome.ALREADY_USED);
        }

        @Test
        @DisplayName("a class code scanned once is refused the second time")
        void scannedClassCodeIsRefusedAgain() {
            Issued issued = service.issueForClass(
                    registration(LocalDate.now().plusDays(1)), QrSettlementMode.CONFIRM_CASH);

            assertThat(service.consume(issued.credential(), User.builder().id(COACH_USER).build())).isTrue();
            assertThat(scan(issued)).isEqualTo(QrScanOutcome.ALREADY_USED);
        }

        @Test
        @DisplayName("REPLAY BY REGENERATE: a scanned session code cannot be regenerated into a fresh one")
        void regenerateRefusesAScannedSessionCode() {
            Issued issued = service.issueForBooking(
                    booking(LocalDateTime.now().plusDays(1)), QrSettlementMode.RELEASE_HELD);
            issued.credential().setStatus(QrStatus.USED);
            when(credentialRepository.findByPublicId(issued.credential().getPublicId()))
                    .thenReturn(Optional.of(issued.credential()));
            clearInvocations(credentialRepository);

            assertThatThrownBy(() -> service.regenerate(issued.credential().getPublicId()))
                    .isInstanceOf(ConflictException.class);
            verify(credentialRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("REPLAY BY REGENERATE: a scanned class code cannot be regenerated either")
        void regenerateRefusesAScannedClassCode() {
            Issued issued = service.issueForClass(
                    registration(LocalDate.now().plusDays(1)), QrSettlementMode.RELEASE_HELD);
            issued.credential().setStatus(QrStatus.USED);
            when(credentialRepository.findByPublicId(issued.credential().getPublicId()))
                    .thenReturn(Optional.of(issued.credential()));
            clearInvocations(credentialRepository);

            assertThatThrownBy(() -> service.regenerate(issued.credential().getPublicId()))
                    .isInstanceOf(ConflictException.class);
            verify(credentialRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("a session that has ended cannot be given a new code")
        void regenerateRefusesAFinishedSession() {
            Issued issued = service.issueForBooking(
                    booking(LocalDateTime.now().minusMinutes(5)), QrSettlementMode.RELEASE_HELD);
            when(credentialRepository.findByPublicId(issued.credential().getPublicId()))
                    .thenReturn(Optional.of(issued.credential()));

            assertThatThrownBy(() -> service.regenerate(issued.credential().getPublicId()))
                    .isInstanceOf(ConflictException.class);
            assertThat(issued.credential().getStatus()).isEqualTo(QrStatus.ACTIVE);
        }

        @Test
        @DisplayName("regenerating a live session code keeps the session's end, not a fresh fifteen minutes")
        void regenerateKeepsTheSessionEnd() {
            LocalDateTime end = LocalDateTime.now().plusDays(4).withNano(0);
            Issued issued = service.issueForBooking(booking(end), QrSettlementMode.RELEASE_HELD);
            when(credentialRepository.findByPublicId(issued.credential().getPublicId()))
                    .thenReturn(Optional.of(issued.credential()));

            Issued replacement = service.regenerate(issued.credential().getPublicId());

            assertThat(issued.credential().getStatus()).isEqualTo(QrStatus.REVOKED);
            assertThat(replacement.credential().getExpiresAt()).isEqualTo(end);
            assertThat(replacement.credential().getStatus()).isEqualTo(QrStatus.ACTIVE);
        }
    }

    @Nested
    @DisplayName("a cancelled booking or place has no working code")
    class Cancelled {

        @Test
        @DisplayName("cancelling a booking kills its code, though the session is still ahead")
        void cancelledBookingIsRefused() {
            Booking booking = booking(LocalDateTime.now().plusDays(2));
            Issued issued = service.issueForBooking(booking, QrSettlementMode.RELEASE_HELD);
            booking.setStatus(BookingStatus.CANCELLED);

            assertThat(scan(issued)).isEqualTo(QrScanOutcome.REVOKED);
            assertThat(QrCredentialService.subjectCancelled(issued.credential())).isTrue();
        }

        @Test
        @DisplayName("cancelling a class place kills its code")
        void cancelledClassPlaceIsRefused() {
            ClassRegistration registration = registration(LocalDate.now().plusDays(2));
            Issued issued = service.issueForClass(registration, QrSettlementMode.RELEASE_HELD);
            registration.setStatus(RegistrationStatus.CANCELLED);

            assertThat(scan(issued)).isEqualTo(QrScanOutcome.REVOKED);
        }

        @Test
        @DisplayName("registering again on the reused row replaces the old, still-live code")
        void reRegisteringReplacesTheOldClassCode() {
            ClassRegistration registration = registration(LocalDate.now().plusDays(2));
            Issued first = service.issueForClass(registration, QrSettlementMode.RELEASE_HELD);
            when(credentialRepository.findActiveByClassRegistrationId(registration.getId()))
                    .thenReturn(Optional.of(first.credential()));

            Issued second = service.issueForClass(registration, QrSettlementMode.CONFIRM_CASH);

            assertThat(first.credential().getStatus()).isEqualTo(QrStatus.REVOKED);
            assertThat(second.credential().getStatus()).isEqualTo(QrStatus.ACTIVE);
        }
    }

    @Nested
    @DisplayName("a reschedule moves the code with the session")
    class Reschedule {

        @Test
        @DisplayName("the code's expiry follows the booking to its new end time")
        void followRescheduleMovesTheExpiry() {
            Booking booking = booking(LocalDateTime.now().plusDays(1).withNano(0));
            Issued issued = service.issueForBooking(booking, QrSettlementMode.RELEASE_HELD);
            when(credentialRepository.findActiveByBookingId(booking.getId()))
                    .thenReturn(Optional.of(issued.credential()));
            LocalDateTime later = LocalDateTime.now().plusDays(6).withNano(0);
            booking.setScheduledEnd(later);

            service.followReschedule(booking);

            assertThat(issued.credential().getExpiresAt()).isEqualTo(later);
        }

        @Test
        @DisplayName("a code that lapsed under the old fifteen-minute rule comes back for a session still ahead")
        void followRescheduleRevivesALapsedCode() {
            Booking booking = booking(LocalDateTime.now().plusDays(1));
            Issued issued = service.issueForBooking(booking, QrSettlementMode.RELEASE_HELD);
            issued.credential().setExpiresAt(LocalDateTime.now().minusDays(1));
            when(credentialRepository.findActiveByBookingId(booking.getId()))
                    .thenReturn(Optional.of(issued.credential()));

            service.followReschedule(booking);

            assertThat(issued.credential().isLive()).isTrue();
        }
    }
}
