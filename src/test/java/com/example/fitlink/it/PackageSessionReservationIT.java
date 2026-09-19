package com.example.fitlink.it;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingPaymentMethod;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.pkg.repository.PackageCancellationDecisionRepository;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.pkg.service.PackageCancellationService;
import com.example.fitlink.user.service.SuspensionCascadeService;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a booked package session reserves, and what completing it takes — against
 * real Postgres.
 *
 * <h2>The rule (owner decision, 2026-09-12)</h2>
 * A session comes off a session-count package only when a code is scanned. An
 * upcoming CONFIRMED booking reserves one until then, so a walk-in cannot take
 * the session somebody has booked. Once the booking's own code is scanned the
 * session is already off the package, so the booking stops reserving —
 * counting it as well would take the same session twice until it completed.
 * Completion takes nothing.
 *
 * <h2>Why integration rather than unit</h2>
 * The first half of the rule is a correlated {@code NOT EXISTS} in JPQL
 * ({@code BookingRepository.countConfirmedByClientPackageId}) and a boolean
 * {@code COUNT} ({@code QrCredentialRepository.existsUsedByBookingId}). A mocked
 * repository returns whatever it is told; only the database can say whether
 * those queries mean what their javadoc says. {@code QrPackageSettlementTest}
 * already covers the half that is control flow.
 *
 * <p>A scan is staged by setting the code's status in SQL rather than by
 * running settlement, which would also take the session and move money — this
 * is about what the queries and completion do with a scanned code, not about
 * how a code gets scanned.
 *
 * <p><b>Verified able to fail</b>, each once, 2026-09-14. Removing the
 * {@code NOT EXISTS} from {@code countConfirmedByClientPackageId} fails
 * {@code scannedBookingNoLongerReserves} and
 * {@code walkInNotRefusedByADoubleCount}. Putting
 * {@code consumeSessionIfApplicable} back into {@code completeBooking} fails
 * both {@code Completion} tests. Dropping {@code AND q.status = 'USED'} from
 * {@code existsUsedByBookingId} fails {@code onlyAUsedCodeOnThatBookingCounts}.
 */
class PackageSessionReservationIT extends IntegrationTestBase {

    private static final int PURCHASED = 5;

    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingService bookingService;
    @Autowired private AvailabilitySlotRepository availabilitySlotRepository;
    @Autowired private ClientPackageService clientPackageService;
    @Autowired private ClientPackageRepository clientPackageRepository;
    @Autowired private CoachPackageRepository coachPackageRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private CoachProfileRepository coachProfileRepository;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private PackageCancellationService packageCancellationService;
    @Autowired private PackageCancellationDecisionRepository decisionRepository;
    @Autowired private SuspensionCascadeService suspensionCascadeService;
    @Autowired private UserRepository userRepository;

    private Long coachId;
    private Long clientId;
    /** Each booking needs its own slot, and one coach's slots on one day need different hours. */
    private int nextHour;

    @BeforeEach
    void world() {
        coachId = fixtures.coach();
        clientId = fixtures.client();
        nextHour = 6;
    }

    @Nested
    @DisplayName("what a booking reserves")
    class Reservation {

        @Test
        @DisplayName("an upcoming booking reserves its session until its code is scanned")
        void unscannedBookingReserves() {
            Long pkg = sessionPackage(3);
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThat(bookingRepository.countConfirmedByClientPackageId(pkg)).isEqualTo(1);
        }

        @Test
        @DisplayName("a booking whose code was scanned reserves nothing more — its session is already off")
        void scannedBookingNoLongerReserves() {
            Long pkg = sessionPackage(3);
            markUsed(issueCode(booking(pkg, BookingStatus.CONFIRMED)));
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThat(bookingRepository.countConfirmedByClientPackageId(pkg))
                    .as("only the unscanned booking still holds a session")
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("a revoked code is not a scan — its booking still reserves")
        void revokedCodeIsNotAScan() {
            Long pkg = sessionPackage(3);
            markRevoked(issueCode(booking(pkg, BookingStatus.CONFIRMED)));

            assertThat(bookingRepository.countConfirmedByClientPackageId(pkg)).isEqualTo(1);
        }

        @Test
        @DisplayName("completed and cancelled bookings reserve nothing")
        void finishedBookingsReserveNothing() {
            Long pkg = sessionPackage(3);
            booking(pkg, BookingStatus.COMPLETED);
            booking(pkg, BookingStatus.CANCELLED);

            assertThat(bookingRepository.countConfirmedByClientPackageId(pkg)).isZero();
        }

        @Test
        @DisplayName("a walk-in may take the session left after a booked scan took its own")
        void walkInNotRefusedByADoubleCount() {
            // Two left: the scanned booking has already taken its session, and
            // one more booking is upcoming. 2 − 1 reserved leaves one for a
            // walk-in. Counting the scanned booking too leaves none, and refuses
            // the client a session they paid for.
            Long pkg = sessionPackage(2);
            markUsed(issueCode(booking(pkg, BookingStatus.CONFIRMED)));
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThatCode(() -> clientPackageService.requireScannable(pkg))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("a walk-in is refused when every session left is booked")
        void walkInRefusedWhenEverySessionIsBooked() {
            Long pkg = sessionPackage(1);
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThatThrownBy(() -> clientPackageService.requireScannable(pkg))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already booked");
        }
    }

    @Nested
    @DisplayName("whether a booking's code was scanned")
    class ScannedCheck {

        @Test
        @DisplayName("true only for the booking whose own code is USED")
        void onlyAUsedCodeOnThatBookingCounts() {
            Long pkg = sessionPackage(4);
            Long scanned = booking(pkg, BookingStatus.CONFIRMED);
            markUsed(issueCode(scanned));
            Long live = booking(pkg, BookingStatus.CONFIRMED);
            issueCode(live);
            Long revoked = booking(pkg, BookingStatus.CONFIRMED);
            markRevoked(issueCode(revoked));
            Long noCode = booking(pkg, BookingStatus.CONFIRMED);

            assertThat(credentialRepository.existsUsedByBookingId(scanned)).isTrue();
            assertThat(credentialRepository.existsUsedByBookingId(live)).isFalse();
            assertThat(credentialRepository.existsUsedByBookingId(revoked)).isFalse();
            assertThat(credentialRepository.existsUsedByBookingId(noCode)).isFalse();
        }
    }

    @Nested
    @DisplayName("completing a package booking")
    class Completion {

        @Test
        @DisplayName("unscanned: takes no session, and stops reserving one")
        void unscannedCompletionTakesNothing() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            issueCode(booked);

            bookingService.completeBooking(booked, "SYSTEM");

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
            assertThat(bookingRepository.countConfirmedByClientPackageId(pkg)).isZero();
        }

        @Test
        @DisplayName("after its scan: does not take the session a second time")
        void scannedCompletionDoesNotTakeTwice() {
            // Three bought-and-left before the scan; the scan took one.
            Long pkg = sessionPackage(2);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            markUsed(issueCode(booked));

            bookingService.completeBooking(booked, "COACH");

            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("cancelling a package booking whose code was scanned early (owner decision 2026-09-14)")
    class Cancellation {

        @Test
        @DisplayName("client cancels after the scan: the session the scan took comes back")
        void clientCancelAfterScanHandsSessionBack() {
            // Three left before the scan; the scan took one.
            Long pkg = sessionPackage(2);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            markUsed(issueCode(booked));

            bookingService.cancelBooking(booked);

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("client cancels unscanned: nothing was taken, so nothing is handed back")
        void clientCancelUnscannedReturnsNothing() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            issueCode(booked);

            bookingService.cancelBooking(booked);

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
            assertThat(bookingRepository.countConfirmedByClientPackageId(pkg)).isZero();
        }

        @Test
        @DisplayName("late cancel after the scan, coach chooses CONSUME: one session taken in all, not two")
        void lateCancelAfterScanConsumesOnce() {
            Long pkg = sessionPackage(2);
            Long booked = booking(pkg, BookingStatus.CONFIRMED, LocalDateTime.now().plusHours(2));
            markUsed(issueCode(booked));

            bookingService.cancelBooking(booked);
            packageCancellationService.decide(
                    decisionRepository.findByBookingId(booked).orElseThrow().getId(), "CONSUME");

            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }

        @Test
        @DisplayName("late cancel after the scan, coach chooses RETURN: nothing taken")
        void lateCancelAfterScanReturnedTakesNothing() {
            Long pkg = sessionPackage(2);
            Long booked = booking(pkg, BookingStatus.CONFIRMED, LocalDateTime.now().plusHours(2));
            markUsed(issueCode(booked));

            bookingService.cancelBooking(booked);
            packageCancellationService.decide(
                    decisionRepository.findByBookingId(booked).orElseThrow().getId(), "RETURN");

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("coach cancels after the scan: the session comes back")
        void coachCancelAfterScanHandsSessionBack() {
            Long pkg = sessionPackage(2);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            markUsed(issueCode(booked));

            bookingService.coachCancelBooking(booked, coachId);

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("the coach is suspended after the scan: the package session carries on, taken once")
        void suspensionCascadeAfterScanKeepsSession() {
            Long pkg = sessionPackage(2);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            markUsed(issueCode(booked));

            // A loaded User, not the profile's lazy proxy: the cascade reads its role.
            Long coachUserId = inTransaction(() ->
                    coachProfileRepository.findById(coachId).orElseThrow().getUser().getId());
            suspensionCascadeService.cascadeForUser(userRepository.findById(coachUserId).orElseThrow());

            // Owner decision 2026-09-20: a package session is not cancelled by
            // the coach's suspension, so the scan that took it stands.
            assertThat(bookingRepository.findById(booked).orElseThrow().getStatus())
                    .isEqualTo(BookingStatus.CONFIRMED);
            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }

        @Test
        @DisplayName("never above what was bought")
        void handBackCappedAtPurchased() {
            Long pkg = sessionPackage(PURCHASED);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            markUsed(issueCode(booked));

            bookingService.cancelBooking(booked);

            assertThat(sessionsRemaining(pkg)).isEqualTo(PURCHASED);
        }
    }

    // ── the world ────────────────────────────────────────────────────────────

    private Long sessionPackage(int sessionsRemaining) {
        return inTransaction(() -> {
            CoachProfile coach = coachProfileRepository.findById(coachId).orElseThrow();
            CoachPackage bought = coachPackageRepository.save(CoachPackage.builder()
                    .coach(coach)
                    .name("IT Session Package " + nextHour)
                    .packageType(PackageType.SESSION_COUNT)
                    .sessionCount(PURCHASED)
                    .price(new BigDecimal("1000.00"))
                    .isActive(true)
                    .build());
            return clientPackageRepository.save(ClientPackage.builder()
                    .client(clientProfileRepository.findById(clientId).orElseThrow())
                    .coachPackage(bought)
                    .coach(coach)
                    .sessionsRemaining(sessionsRemaining)
                    .expiresAt(LocalDateTime.now().plusDays(60))
                    .purchasedAt(LocalDateTime.now())
                    .pricePaid(new BigDecimal("1000.00"))
                    .paymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED)
                    .build()).getId();
        });
    }

    private Long booking(Long clientPackageId, BookingStatus status) {
        return booking(clientPackageId, status, null);
    }

    /** {@code startsAt} overrides the slot's time (30 days out) — for a start inside the
     *  late-cancellation window. Null keeps the slot's. */
    private Long booking(Long clientPackageId, BookingStatus status, LocalDateTime startsAt) {
        Long slotId = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(nextHour++, 0));
        return inTransaction(() -> {
            AvailabilitySlot slot = availabilitySlotRepository.findById(slotId).orElseThrow();
            LocalDateTime start = startsAt != null ? startsAt
                    : LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
            return bookingRepository.save(Booking.builder()
                    .client(clientProfileRepository.findById(clientId).orElseThrow())
                    .coach(slot.getCoach())
                    .availabilitySlot(slot)
                    .sessionType(SessionType.INDIVIDUAL)
                    .status(status)
                    .scheduledStart(start)
                    .scheduledEnd(start.plusHours(1))
                    .price(BigDecimal.ZERO)
                    .clientPackage(clientPackageRepository.findById(clientPackageId).orElseThrow())
                    .paymentMethod(BookingPaymentMethod.PACKAGE)
                    .build()).getId();
        });
    }

    /** The booking's session code, issued the way booking creation issues it. */
    private Long issueCode(Long bookingId) {
        return inTransaction(() -> credentialService.issueForBooking(
                        bookingRepository.findById(bookingId).orElseThrow(),
                        QrSettlementMode.RELEASE_HELD)
                .credential().getId());
    }

    private void markUsed(Long credentialId) {
        jdbc.update("UPDATE qr_credentials SET status = 'USED', used_at = now(), use_count = 1 "
                + "WHERE id = ?", credentialId);
    }

    private void markRevoked(Long credentialId) {
        jdbc.update("UPDATE qr_credentials SET status = 'REVOKED', revoked_at = now() "
                + "WHERE id = ?", credentialId);
    }

    private int sessionsRemaining(Long clientPackageId) {
        return clientPackageRepository.findById(clientPackageId).orElseThrow().getSessionsRemaining();
    }
}
