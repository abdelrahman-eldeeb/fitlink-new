package com.example.fitlink.it;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrImageService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The in-app redemption flow, attacked over HTTP.
 *
 * <p>Everything here goes through the running application — the security
 * filter chain, RoleGuard, the controller, the rate limiter and Postgres —
 * because the claims under test are about that whole path. A service-level test
 * cannot say "an anonymous request gets 401", and that is attack 2.
 *
 * <p>The setup is one session a client booked with a coach who works at a gym,
 * so there are two legitimate scanners (the coach and that gym's manager) and
 * any number of illegitimate ones.
 *
 * <p>After every refusal the credential is asserted still ACTIVE. A refusal that
 * also burned the code would be a denial of service against the honest client
 * — anyone who photographed the screen could kill it — so "refused" and "left
 * alone" are asserted together.
 */
class QrInAppRedemptionIT extends IntegrationTestBase {

    private static final String VERIFY = "/api/qr/verify";

    @Autowired private QrCredentialService credentialService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private QrImageService imageService;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private BookingRepository bookingRepository;

    private Long gymId;
    private Fixtures.Session session;
    private Long credentialId;
    /** What the client's screen shows: the decoded image, exactly. */
    private String scannedPayload;
    private String rawToken;

    @BeforeEach
    void clientShowsTheirCode() throws Exception {
        // The limiter is a singleton that outlives the truncation between
        // tests, and ids restart at 1 — without this, one test's guesser is the
        // next test's honest coach.
        rateLimiter.clear();

        gymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        session = fixtures.paidSessionFor(coachId, new BigDecimal("300.00"),
                SettlementStatus.HELD, LocalTime.of(9, 0));

        var issued = inTransaction(() -> {
            Booking booking = bookingRepository.findById(session.bookingId()).orElseThrow();
            return credentialService.issueForBooking(booking, QrSettlementMode.RELEASE_HELD);
        });
        credentialId = issued.credential().getId();
        rawToken = issued.rawToken();

        // Read back out of the PNG the client is served, the way a camera
        // would, rather than assembled from the token: the test is about what
        // the picture says.
        byte[] png = imageService.pngFor(rawToken, 320);
        var image = ImageIO.read(new ByteArrayInputStream(png));
        scannedPayload = new QRCodeReader().decode(new BinaryBitmap(
                new HybridBinarizer(new BufferedImageLuminanceSource(image))),
                // An exact generated image, not a photo. Without this hint the
                // general-purpose locator misses the finder patterns in some
                // tokens' images at a one-module margin — a flaky test, not an
                // unreadable code (on screen the card adds a wide white border).
                java.util.Map.of(com.google.zxing.DecodeHintType.PURE_BARCODE, Boolean.TRUE)).getText();
    }

    private HttpReply scan(String bearer, String payload) {
        return post(VERIFY, bearer, null, "{\"token\":\"" + payload + "\"}");
    }

    private String status() {
        return inTransaction(() -> credentialRepository.findById(credentialId).orElseThrow()
                .getStatus().name());
    }

    private static String randomGuess() {
        return QrPayload.PREFIX + "v1." + UUID.randomUUID().toString().replace("-", "")
                + "." + UUID.randomUUID().toString().replace("-", "").substring(0, 22);
    }

    // ── the happy path ───────────────────────────────────────────────────────

    @Test
    @DisplayName("client shows the code, the coach scans it in the app, the server redeems it")
    void coachRedeems() {
        HttpReply reply = scan(fixtures.tokenForCoach(session.coachProfileId()), scannedPayload);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"status\":\"VALID\"").contains("\"redeemedAt\":\"");
        assertThat(status()).isEqualTo("USED");
    }

    @Test
    @DisplayName("the coach's gym may redeem it as well")
    void affiliatedGymRedeems() {
        HttpReply reply = scan(fixtures.tokenForGymManager(gymId), scannedPayload);

        assertThat(reply.body()).contains("\"status\":\"VALID\"");
        assertThat(status()).isEqualTo("USED");
    }

    // ── attack 1: an external camera ─────────────────────────────────────────

    @Test
    @DisplayName("attack 1 — the code is text, not a link, and names nobody")
    void externalCameraSeesNothingToOpen() {
        assertThat(scannedPayload)
                .startsWith(QrPayload.PREFIX)
                .doesNotContainIgnoringCase("http")
                .doesNotContain("://")
                .doesNotContain("/qr/");
        // No id of any party appears in it. Ids here are small numbers, so a
        // plain contains() would match base64 by accident; check the delimited
        // forms an id would take instead.
        String body = scannedPayload.substring(QrPayload.PREFIX.length());
        for (Long id : List.of(session.clientUserId(), session.clientProfileId(),
                session.coachUserId(), session.coachProfileId(), session.bookingId(), gymId)) {
            assertThat(body).doesNotContain(":" + id + ":").doesNotContain("/" + id);
        }
    }

    @Test
    @DisplayName("attack 1 — whatever an external reader does with the text, it cannot redeem it")
    void externalReaderCannotRedeem() {
        // All an external reader can do with the text is send it somewhere
        // without a FitLink session.
        assertThat(scan(null, scannedPayload).status()).isEqualTo(401);
        assertThat(status()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("the bare token of the old URL-era code is refused even from the right coach")
    void bareTokenIsRefused() {
        HttpReply reply = scan(fixtures.tokenForCoach(session.coachProfileId()), rawToken);

        assertThat(reply.body()).contains("\"status\":\"INVALID\"");
        assertThat(status()).isEqualTo("ACTIVE");
    }

    // ── attacks 2 and 3: no session, and the wrong kind of session ───────────

    @Test
    @DisplayName("attack 2 — an anonymous request is 401 and a bogus bearer is too")
    void anonymousIsUnauthorized() {
        assertThat(scan(null, scannedPayload).status()).isEqualTo(401);
        assertThat(scan("not-a-real-session", scannedPayload).status()).isEqualTo(401);
        assertThat(status()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("attack 3 — the client, even the one holding the code, is 403")
    void clientIsForbidden() {
        assertThat(scan(fixtures.tokenForClient(session.clientProfileId()), scannedPayload).status())
                .isEqualTo(403);
        assertThat(scan(fixtures.tokenForClient(fixtures.client()), scannedPayload).status())
                .isEqualTo(403);
        assertThat(status()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("an administrator has no scanner either — refused by the endpoint, not only by RoleGuard")
    void adminIsForbidden() {
        // RoleGuard lets every admin through, so this 403 can only come from
        // the endpoint's own check.
        assertThat(scan(fixtures.adminToken(), scannedPayload).status()).isEqualTo(403);
        assertThat(status()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("a suspended coach's session stops redeeming this code at once")
    void suspendedCoachIsRefused() {
        String bearer = fixtures.tokenForCoach(session.coachProfileId());
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", session.coachUserId());

        // Owner decision 2026-09-19: the session survives for the scanner, but a
        // suspended coach serves only existing packages, and this coach has none
        // — so the scanner is off. SuspendedStaffScannerOnlyIT has the rest.
        assertThat(scan(bearer, scannedPayload).body()).contains("\"status\":\"SCANNER_DISABLED\"");
        assertThat(status()).isEqualTo("ACTIVE");
    }

    // ── attack 4: the wrong gym or coach, however the request is dressed ─────

    @Test
    @DisplayName("attack 4 — another gym and another coach are refused, and the code survives")
    void wrongScannerIsRefused() {
        Long otherGym = fixtures.gym();
        Long otherCoach = fixtures.coach();

        assertThat(scan(fixtures.tokenForGymManager(otherGym), scannedPayload).body())
                .contains("\"status\":\"NOT_AUTHORIZED\"");
        assertThat(scan(fixtures.tokenForCoach(otherCoach), scannedPayload).body())
                .contains("\"status\":\"NOT_AUTHORIZED\"");
        assertThat(status()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("attack 4 — naming the right gym, coach and role in the body changes nothing")
    void requestParametersAreIgnored() {
        String otherGymManager = fixtures.tokenForGymManager(fixtures.gym());
        String dressedUp = "{\"token\":\"" + scannedPayload + "\""
                + ",\"gymId\":" + gymId
                + ",\"coachId\":" + session.coachProfileId()
                + ",\"scannerUserId\":" + session.coachUserId()
                + ",\"role\":\"COACH\"}";

        HttpReply reply = post(VERIFY, otherGymManager, null, dressedUp);

        assertThat(reply.body()).contains("\"status\":\"NOT_AUTHORIZED\"");
        assertThat(status()).isEqualTo("ACTIVE");
    }

    // ── attack 5: replay ─────────────────────────────────────────────────────

    @Test
    @DisplayName("attack 5 — the same code twice: first redeems, second is already used")
    void replayIsRefused() {
        String coach = fixtures.tokenForCoach(session.coachProfileId());

        assertThat(scan(coach, scannedPayload).body()).contains("\"status\":\"VALID\"");
        assertThat(scan(coach, scannedPayload).body()).contains("\"status\":\"ALREADY_USED\"");
        assertThat(scan(fixtures.tokenForGymManager(gymId), scannedPayload).body())
                .contains("\"status\":\"ALREADY_USED\"");
    }

    // ── attack 6: guessing ───────────────────────────────────────────────────

    @Test
    @DisplayName("attack 6 — guesses all look alike, then the guesser is locked out")
    void guessingIsThrottled() {
        String guesser = fixtures.tokenForCoach(fixtures.coach());

        for (int i = 0; i < 10; i++) {
            HttpReply reply = scan(guesser, randomGuess());
            assertThat(reply.status()).isEqualTo(200);
            // One uniform refusal: nothing about how close a guess came.
            assertThat(reply.body()).isEqualTo("{\"status\":\"INVALID\",\"message\":\"INVALID QR CODE\"}");
        }

        HttpReply locked = scan(guesser, randomGuess());
        assertThat(locked.status()).isEqualTo(429);
        assertThat(locked.body()).contains("TOO_MANY_ATTEMPTS");
    }

    @Test
    @DisplayName("attack 6 — a locked-out scanner is refused even the real code; honest desks are not")
    void lockoutIsPerScanner() {
        // The rightful coach, having scanned garbage ten times.
        String coach = fixtures.tokenForCoach(session.coachProfileId());
        for (int i = 0; i < 10; i++) scan(coach, "not a fitlink code " + i);

        assertThat(scan(coach, scannedPayload).status()).isEqualTo(429);
        assertThat(status()).isEqualTo("ACTIVE");

        // The gym manager at the same desk is not held responsible for it.
        assertThat(scan(fixtures.tokenForGymManager(gymId), scannedPayload).body())
                .contains("\"status\":\"VALID\"");
    }

    @Test
    @DisplayName("expired and already-used refusals do not count towards the lockout")
    void honestRefusalsDoNotLockOut() {
        String coach = fixtures.tokenForCoach(session.coachProfileId());
        assertThat(scan(coach, scannedPayload).body()).contains("VALID");
        // A client showing a stale screen, over and over.
        for (int i = 0; i < 9; i++) {
            assertThat(scan(coach, scannedPayload).body()).contains("ALREADY_USED");
        }

        Fixtures.Session next = fixtures.paidSessionFor(session.coachProfileId(),
                new BigDecimal("300.00"), SettlementStatus.HELD, LocalTime.of(11, 0));
        String nextToken = inTransaction(() -> credentialService.issueForBooking(
                bookingRepository.findById(next.bookingId()).orElseThrow(),
                QrSettlementMode.RELEASE_HELD).rawToken());

        assertThat(scan(coach, QrPayload.of(nextToken)).body()).contains("\"status\":\"VALID\"");
    }

    // ── attack 7: two scanners at once ───────────────────────────────────────

    @Test
    @DisplayName("attack 7 — the coach and the gym scan at the same instant: exactly one redeems")
    void concurrentScannersRedeemOnce() {
        String coach = fixtures.tokenForCoach(session.coachProfileId());
        String gym = fixtures.tokenForGymManager(gymId);
        AtomicInteger turn = new AtomicInteger();

        List<Attempt<HttpReply>> attempts = race(6,
                () -> scan(turn.getAndIncrement() % 2 == 0 ? coach : gym, scannedPayload));

        assertThat(attempts).allSatisfy(a -> assertThat(a.succeeded()).isTrue());
        long valid = attempts.stream()
                .filter(a -> a.value().body().contains("\"status\":\"VALID\"")).count();
        long used = attempts.stream()
                .filter(a -> a.value().body().contains("\"status\":\"ALREADY_USED\"")).count();

        assertThat(valid).as("exactly one scan redeems").isEqualTo(1);
        assertThat(used).as("every other scan is told it was already used").isEqualTo(5);
        assertThat(status()).isEqualTo("USED");
        assertThat(inTransaction(() -> credentialRepository.findById(credentialId).orElseThrow()
                .getUseCount())).isEqualTo(1);
    }
}
