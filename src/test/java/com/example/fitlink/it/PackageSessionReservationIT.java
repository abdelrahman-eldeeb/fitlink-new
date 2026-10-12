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
import com.example.fitlink.pkg.service.PackageVisitService;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a booked package session reserves, and what takes it — against real
 * Postgres.
 *
 * <h2>The rule (phase_bs, owner brief 2026-09-25)</h2>
 * A session comes off a session-count package when a <b>scanned</b> session is
 * <b>completed</b> — never at booking, never at the scan alone. A live booking,
 * scanned or not, reserves its session until then, so a walk-in cannot take a
 * session somebody holds. Completion takes exactly one: the claim on
 * {@code bookings.package_session_used_at} lets one caller win, so a repeated
 * tap, a retried request or an admin re-completing takes nothing more. A walk-in
 * on the package pass is a {@code package_visits} row that holds one session
 * until the package's coach completes it. Cancelling takes nothing; the
 * existing no-show forfeit and the coach's late-cancel CONSUME stand.
 *
 * <p>A scan is staged in SQL (the code USED, the booking's {@code attended_at}
 * set — what QrSettlementService.settleSession writes), so this is about what
 * the queries and completion do with it, not about how a code gets scanned.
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
    @Autowired private PackageVisitService packageVisitService;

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
    @DisplayName("what holds a session")
    class Reservation {

        @Test
        @DisplayName("an upcoming booking reserves its session")
        void unscannedBookingReserves() {
            Long pkg = sessionPackage(3);
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThat(clientPackageService.reservedSessions(pkg)).isEqualTo(1);
        }

        @Test
        @DisplayName("a scanned, not yet completed booking still reserves — the scan took nothing")
        void scannedBookingStillReserves() {
            Long pkg = sessionPackage(3);
            scan(booking(pkg, BookingStatus.CONFIRMED));
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThat(clientPackageService.reservedSessions(pkg)).isEqualTo(2);
            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("completed and cancelled bookings reserve nothing")
        void finishedBookingsReserveNothing() {
            Long pkg = sessionPackage(3);
            booking(pkg, BookingStatus.COMPLETED);
            booking(pkg, BookingStatus.CANCELLED);

            assertThat(clientPackageService.reservedSessions(pkg)).isZero();
        }

        @Test
        @DisplayName("a walk-in is refused when scanned-but-unfinished bookings hold every session left")
        void walkInRefusedWhileScannedBookingsHoldTheRest() {
            Long pkg = sessionPackage(2);
            scan(booking(pkg, BookingStatus.CONFIRMED));
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThatThrownBy(() -> clientPackageService.requireScannable(pkg))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already booked");
        }

        @Test
        @DisplayName("a walk-in waiting for the coach holds a session too")
        void pendingVisitReserves() {
            Long pkg = sessionPackage(1);
            visit(pkg);

            assertThat(clientPackageService.reservedSessions(pkg)).isEqualTo(1);
            assertThatThrownBy(() -> clientPackageService.requireScannable(pkg))
                    .isInstanceOf(ConflictException.class);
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
        @DisplayName("10 bought: booked 10, scanned 10, coach completes 9 — the brief's example")
        void theBriefsExample() {
            Long pkg = sessionPackage(PURCHASED);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            assertThat(sessionsRemaining(pkg)).as("booked").isEqualTo(PURCHASED);
            scan(booked);
            assertThat(sessionsRemaining(pkg)).as("scanned").isEqualTo(PURCHASED);

            HttpReply done = patch("/api/bookings/" + booked + "/complete", fixtures.tokenForCoach(coachId), null);
            assertThat(done.status()).as(done.body()).isEqualTo(200);

            assertThat(sessionsRemaining(pkg)).as("completed").isEqualTo(PURCHASED - 1);
            assertThat(clientPackageService.reservedSessions(pkg)).isZero();
        }

        @Test
        @DisplayName("unscanned: takes no session, and stops reserving one")
        void unscannedCompletionTakesNothing() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            issueCode(booked);

            bookingService.completeBooking(booked, "SYSTEM");

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
            assertThat(clientPackageService.reservedSessions(pkg)).isZero();
        }

        @Test
        @DisplayName("completed twice (a double tap): exactly one session")
        void completingTwiceTakesOne() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);
            String coach = fixtures.tokenForCoach(coachId);

            assertThat(patch("/api/bookings/" + booked + "/complete", coach, null).status()).isEqualTo(200);
            assertThat(patch("/api/bookings/" + booked + "/complete", coach, null).status()).isEqualTo(200);

            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }

        @Test
        @DisplayName("the claim itself: two calls at once take one session")
        void concurrentTakesTakeOne() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);

            var attempts = race(4, () -> inTransaction(() -> clientPackageService.takeSessionForCompletedBooking(
                    bookingRepository.findById(booked).orElseThrow())));

            assertThat(attempts.stream().filter(a -> a.succeeded() && Boolean.TRUE.equals(a.value()))).hasSize(1);
            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }

        @Test
        @DisplayName("admin reopens then re-completes: the session goes back, then is taken once — net one")
        void adminReopenAndRecompleteNetsOne() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);
            patch("/api/bookings/" + booked + "/complete", fixtures.tokenForCoach(coachId), null);
            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
            String admin = fixtures.adminToken();

            assertThat(patch("/api/admin/bookings/" + booked + "/status", admin,
                    "{\"status\":\"ATTENDED\"}").status()).isEqualTo(200);
            assertThat(sessionsRemaining(pkg)).as("reopened").isEqualTo(3);
            assertThat(clientPackageService.reservedSessions(pkg)).as("live again, holding it").isEqualTo(1);

            assertThat(patch("/api/admin/bookings/" + booked + "/status", admin,
                    "{\"status\":\"COMPLETED\"}").status()).isEqualTo(200);
            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("cancelling or no-showing a package booking")
    class Cancellation {

        @Test
        @DisplayName("client cancels after the scan: nothing was taken, nothing handed back, nothing held")
        void clientCancelAfterScanTakesNothing() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);

            bookingService.cancelBooking(booked);

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
            assertThat(clientPackageService.reservedSessions(pkg)).isZero();
        }

        @Test
        @DisplayName("late cancel after the scan, coach chooses CONSUME: exactly one taken")
        void lateCancelAfterScanConsumesOnce() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED, LocalDateTime.now().plusHours(2));
            scan(booked);

            bookingService.cancelBooking(booked);
            packageCancellationService.decide(
                    decisionRepository.findByBookingId(booked).orElseThrow().getId(), "CONSUME");

            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }

        @Test
        @DisplayName("late cancel, coach chooses RETURN: nothing taken")
        void lateCancelReturnedTakesNothing() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED, LocalDateTime.now().plusHours(2));
            scan(booked);

            bookingService.cancelBooking(booked);
            packageCancellationService.decide(
                    decisionRepository.findByBookingId(booked).orElseThrow().getId(), "RETURN");

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("coach cancels after the scan: nothing taken")
        void coachCancelAfterScanTakesNothing() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);

            bookingService.coachCancelBooking(booked, coachId);

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("the coach is suspended after the scan: the booking carries on, still holding its session")
        void suspensionCascadeAfterScanKeepsSession() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);

            Long coachUserId = inTransaction(() ->
                    coachProfileRepository.findById(coachId).orElseThrow().getUser().getId());
            suspensionCascadeService.cascadeForUser(userRepository.findById(coachUserId).orElseThrow());

            assertThat(bookingRepository.findById(booked).orElseThrow().getStatus())
                    .isEqualTo(BookingStatus.CONFIRMED);
            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
            assertThat(clientPackageService.reservedSessions(pkg)).isEqualTo(1);
        }

        @Test
        @DisplayName("admin no-show: the existing rule forfeits the reserved session, once; a second no-show takes nothing")
        void noShowForfeitsOnce() {
            Long pkg = sessionPackage(3);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            issueCode(booked);
            String admin = fixtures.adminToken();

            assertThat(patch("/api/admin/bookings/" + booked + "/status", admin,
                    "{\"status\":\"NO_SHOW\"}").status()).isEqualTo(200);
            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
            assertThat(patch("/api/admin/bookings/" + booked + "/status", admin,
                    "{\"status\":\"NO_SHOW\"}").status()).isEqualTo(200);
            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
        }

        @Test
        @DisplayName("a session handed back never lifts the package above what was bought, and only once")
        void handBackOnceAndCapped() {
            Long pkg = sessionPackage(PURCHASED);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);
            bookingService.completeBooking(booked, "COACH");
            assertThat(sessionsRemaining(pkg)).isEqualTo(PURCHASED - 1);

            boolean first = inTransaction(() -> clientPackageService.returnSessionIfTaken(
                    bookingRepository.findById(booked).orElseThrow()));
            boolean second = inTransaction(() -> clientPackageService.returnSessionIfTaken(
                    bookingRepository.findById(booked).orElseThrow()));

            assertThat(first).isTrue();
            assertThat(second).isFalse();
            assertThat(sessionsRemaining(pkg)).isEqualTo(PURCHASED);
        }

        @Test
        @DisplayName("no sessions left: a new booking on the package is refused")
        void cannotBookWithNoneLeft() {
            Long pkg = sessionPackage(1);
            issueCode(booking(pkg, BookingStatus.CONFIRMED));

            assertThatThrownBy(() -> clientPackageService.requireValidCredit(pkg, clientId, false, coachId, LocalDate.now().plusDays(1)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("No sessions remaining");
        }
    }

    @Nested
    @DisplayName("a walk-in on the package pass")
    class WalkIn {

        @Test
        @DisplayName("the scan takes nothing; the package's coach completes it and one session goes, once")
        void coachCompletesVisit() {
            Long pkg = sessionPackage(3);
            Long visit = visit(pkg);
            String coach = fixtures.tokenForCoach(coachId);
            assertThat(sessionsRemaining(pkg)).isEqualTo(3);

            HttpReply pending = getJson("/api/coaches/" + coachId + "/package-visits/pending", coach);
            assertThat(pending.status()).isEqualTo(200);
            assertThat(pending.body()).contains("\"id\":" + visit).contains("\"awaitingCompletion\":true");

            String url = "/api/coaches/" + coachId + "/package-visits/" + visit + "/complete";
            assertThat(patch(url, coach, null).status()).isEqualTo(200);
            assertThat(patch(url, coach, null).status()).as("a second tap").isEqualTo(200);

            assertThat(sessionsRemaining(pkg)).isEqualTo(2);
            assertThat(clientPackageService.reservedSessions(pkg)).isZero();
            assertThat(getJson("/api/coaches/" + coachId + "/package-visits/pending", coach).body()).isEqualTo("[]");
        }

        @Test
        @DisplayName("\"didn't happen\": nothing taken, the session is free again")
        void coachCancelsVisit() {
            Long pkg = sessionPackage(1);
            Long visit = visit(pkg);

            assertThat(patch("/api/coaches/" + coachId + "/package-visits/" + visit + "/cancel",
                    fixtures.tokenForCoach(coachId), null).status()).isEqualTo(200);

            assertThat(sessionsRemaining(pkg)).isEqualTo(1);
            assertThat(clientPackageService.reservedSessions(pkg)).isZero();
        }

        @Test
        @DisplayName("another coach cannot complete it (404), the client cannot (403); nothing is taken")
        void onlyThePackagesCoach() {
            Long pkg = sessionPackage(3);
            Long visit = visit(pkg);
            Long other = fixtures.coach();

            assertThat(patch("/api/coaches/" + other + "/package-visits/" + visit + "/complete",
                    fixtures.tokenForCoach(other), null).status()).isEqualTo(404);
            assertThat(patch("/api/coaches/" + coachId + "/package-visits/" + visit + "/complete",
                    fixtures.tokenForCoach(other), null).status()).isEqualTo(404);
            assertThat(patch("/api/coaches/" + coachId + "/package-visits/" + visit + "/complete",
                    fixtures.tokenForClient(clientId), null).status()).isIn(403, 404);

            assertThat(sessionsRemaining(pkg)).isEqualTo(3);
        }

        @Test
        @DisplayName("the client's usage history shows bought / used / left / held and each visit")
        void usageHistory() {
            Long pkg = sessionPackage(4);
            Long booked = booking(pkg, BookingStatus.CONFIRMED);
            scan(booked);
            bookingService.completeBooking(booked, "COACH");
            visit(pkg);

            HttpReply usage = getJson("/api/clients/" + clientId + "/packages/" + pkg + "/usage",
                    fixtures.tokenForClient(clientId));
            assertThat(usage.status()).as(usage.body()).isEqualTo(200);
            assertThat(usage.body()).contains("\"sessionsPurchased\":" + PURCHASED)
                    .contains("\"sessionsLeft\":3").contains("\"sessionsReserved\":1")
                    .contains("\"kind\":\"VISIT\"").contains("\"kind\":\"BOOKING\"");
            assertThat(getJson("/api/clients/" + clientId + "/packages/" + pkg + "/usage",
                    fixtures.tokenForClient(fixtures.client())).status()).isEqualTo(404);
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

    /** What settleSession writes on a scan: the code USED, the booking attended. */
    private void scan(Long bookingId) {
        markUsed(issueCode(bookingId));
        jdbc.update("UPDATE bookings SET attended_at = now() WHERE id = ?", bookingId);
    }

    /** A walk-in as settlePackage records it. */
    private Long visit(Long clientPackageId) {
        return inTransaction(() -> packageVisitService.recordScan(
                clientPackageRepository.findById(clientPackageId).orElseThrow(), null, null, 5).getId());
    }

    private HttpReply getJson(String path, String bearer) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Authorization", "Bearer " + bearer).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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
