package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decisions 2026-09-20: a package a client already holds is finished,
 * whoever is suspended.
 *
 * <ul>
 *   <li>A suspended gym's scanner also redeems its affiliated coaches' package
 *       passes, and is on while any of them has a live package client. The
 *       money is paid per the usual split: the coach (not suspended) can be
 *       sent their share, the gym's share waits (PAYEE_SUSPENDED).</li>
 *   <li>Suspending a coach keeps their clients' booked package sessions — only
 *       one-off paid bookings are cancelled and refunded. The client still sees
 *       the booking, and the suspended coach serves it by scanning its code.</li>
 *   <li>A suspended gym may still assign a package session awaiting a coach to
 *       another coach's in-person slot (and nothing that is not a package
 *       session): the pending-assignment list, the move, the confirm and its
 *       coach list are on the scanner-only allowlist for a gym.</li>
 * </ul>
 */
class SuspendedPackageWorkCarriesOnIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("500.00");
    private static final String STATUS = "/api/auth/account-status";

    @Autowired private BookingService bookingService;
    @Autowired private QrCredentialService credentialService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private QrRateLimiter rateLimiter;

    @BeforeEach
    void freshLimiter() {
        rateLimiter.clear();
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private Long coachUser(Long coach) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
    }

    private Long gymManager(Long gym) {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
    }

    private Long clientUser(Long client) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
    }

    /** Through the admin endpoint, so the suspension cascade runs. */
    private void suspend(Long userId) {
        var reply = patch("/api/admin/users/" + userId + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private Long buyPackage(Long client, Long coachPackage) {
        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_packages WHERE client_profile_id = ? "
                + "ORDER BY id DESC LIMIT 1", Long.class, client);
    }

    private Long book(Long client, Long slot, String type, Long clientPackage, String method, boolean randomCoach) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, type, clientPackage == null ? null : BigDecimal.ZERO,
                clientPackage, null, null, false, randomCoach, method))).id();
    }

    /** An online price, which the fixtures don't set: SessionPricingResolver's "online" type. */
    private void priceOnline(Long coach) {
        jdbc.update("INSERT INTO session_types (name, category, is_active) VALUES ('Online Session', 'COACH', true) "
                + "ON CONFLICT (name, category) DO NOTHING");
        jdbc.update("INSERT INTO coach_session_pricing (coach_profile_id, session_type_id, price_egp) "
                + "SELECT ?, id, ? FROM session_types WHERE name = 'Online Session' AND category = 'COACH'",
                coach, PRICE);
    }

    private String bookingStatus(Long booking) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, booking);
    }

    private String sessionCode(Long booking) {
        return jdbc.queryForObject("SELECT public_id::text FROM qr_credentials WHERE booking_id = ? "
                + "AND status = 'ACTIVE'", String.class, booking);
    }

    private String packagePass(Long client, Long clientPackage) {
        var drawn = post("/api/users/" + clientUser(client) + "/packages/" + clientPackage + "/pass",
                fixtures.tokenForClient(client), null, "{}");
        assertThat(drawn.status()).as(drawn.body()).isEqualTo(200);
        var m = java.util.regex.Pattern.compile("\"publicId\":\"([^\"]+)\"").matcher(drawn.body());
        assertThat(m.find()).as(drawn.body()).isTrue();
        return m.group(1);
    }

    private String payloadOf(String publicId) {
        return inTransaction(() -> QrPayload.of(credentialService.rawTokenFor(
                credentialRepository.findByPublicId(UUID.fromString(publicId)).orElseThrow())));
    }

    private String credentialStatus(String publicId) {
        return jdbc.queryForObject("SELECT status FROM qr_credentials WHERE public_id = ?::uuid",
                String.class, publicId);
    }

    private HttpReply scan(String bearer, String payload) {
        return post("/api/qr/verify", bearer, null, "{\"token\":\"" + payload + "\"}");
    }

    private HttpReply get(String path, String token) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Authorization", "Bearer " + token).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ── 1. a suspended gym's scanner and its coaches' packages ────────────

    @Test
    @DisplayName("suspended gym: its scanner is on for an affiliated coach's package client and redeems the pass; the coach's share is sendable, the gym's waits")
    void suspendedGymRedeemsCoachPackagePass() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long client = fixtures.client();
        Long clientPackage = buyPackage(client, fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON));
        String pass = packagePass(client, clientPackage);
        Long payment = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?",
                Long.class, clientPackage);
        suspend(gymManager(gym));
        String token = fixtures.tokenForGymManager(gym);

        // No membership at all: the coach's package client alone turns it on.
        assertThat(get(STATUS, token).body()).contains("\"scannerEnabled\":true");
        HttpReply reply = scan(token, payloadOf(pass));

        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(reply.body()).contains("\"status\":\"VALID\"").contains("\"purpose\":\"PACKAGE\"");
        assertThat(credentialStatus(pass)).isEqualTo("USED");
        assertThat(fixtures.loyaltyPoints(client)).isPositive();

        // The coach is in good standing: their share goes; the gym's waits.
        var sent = post("/api/admin/payouts/payments/" + payment + "/send", fixtures.adminToken(), null, "{}");
        assertThat(sent.status()).as(sent.body()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coach)).isPositive();
        assertThat(jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("suspended gym: a package session booked with its coach redeems on the gym's scanner; another gym's coach's pass does not")
    void suspendedGymPackageSessionCodeAndStrangers() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long client = fixtures.client();
        Long clientPackage = buyPackage(client, fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON));
        Long booking = book(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)),
                "IN_PERSON", clientPackage, null, false);
        String code = sessionCode(booking);

        Long otherGym = fixtures.gym();
        Long otherCoach = fixtures.coach();
        fixtures.affiliate(otherCoach, otherGym);
        Long otherClient = fixtures.client();
        String foreign = packagePass(otherClient,
                buyPackage(otherClient, fixtures.coachPackage(otherCoach, PRICE, PackageDelivery.IN_PERSON)));
        suspend(gymManager(gym));
        String token = fixtures.tokenForGymManager(gym);

        assertThat(scan(token, payloadOf(foreign)).body()).doesNotContain("\"status\":\"VALID\"");
        assertThat(credentialStatus(foreign)).isEqualTo("ACTIVE");

        HttpReply reply = scan(token, payloadOf(code));
        assertThat(reply.body()).contains("\"status\":\"VALID\"").contains("\"purpose\":\"SESSION\"");
        assertThat(credentialStatus(code)).isEqualTo("USED");
    }

    // ── 2. a suspended coach's booked package sessions ────────────────────

    @Test
    @DisplayName("coach suspended: booked package sessions stay (and still show), one-off paid ones are cancelled and refunded")
    void coachSuspensionKeepsPackageSessions() {
        Long coach = fixtures.coach();
        Long holder = fixtures.client();
        Long clientPackage = buyPackage(holder, fixtures.coachPackage(coach, PRICE));
        Long fromPackage = book(holder, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)),
                "IN_PERSON", clientPackage, null, false);
        Long payer = fixtures.client();
        Long oneOff = book(payer, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(13, 0)),
                "IN_PERSON", null, "VISA", false);
        Map<String, Object> before = jdbc.queryForMap(
                "SELECT expires_at, sessions_remaining FROM client_packages WHERE id = ?", clientPackage);

        suspend(coachUser(coach));

        assertThat(bookingStatus(fromPackage)).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForMap("SELECT expires_at, sessions_remaining FROM client_packages WHERE id = ?",
                clientPackage)).isEqualTo(before);
        assertThat(credentialStatus(sessionCode(fromPackage))).isEqualTo("ACTIVE");
        assertThat(bookingStatus(oneOff)).isEqualTo("CANCELLED");
        assertThat(fixtures.clientBalance(payer)).as("refunded in full").isEqualByComparingTo(PRICE);

        // The client sees it as before.
        var seen = get("/api/bookings/" + fromPackage, fixtures.tokenForClient(holder));
        assertThat(seen.status()).as(seen.body()).isEqualTo(200);
        assertThat(seen.body()).contains("\"status\":\"CONFIRMED\"");
    }

    @Test
    @DisplayName("coach suspended: they serve a kept package session by scanning its session code")
    void suspendedCoachScansPackageSessionCode() {
        Long coach = fixtures.coach();
        Long holder = fixtures.client();
        // A session-count package, so taking the session shows.
        Long coachPackage = fixtures.coachPackage(coach, PRICE);
        jdbc.update("UPDATE coach_packages SET package_type = 'SESSION_COUNT', session_count = 4, "
                + "duration_days = NULL WHERE id = ?", coachPackage);
        Long clientPackage = buyPackage(holder, coachPackage);
        Integer remaining = jdbc.queryForObject("SELECT sessions_remaining FROM client_packages WHERE id = ?",
                Integer.class, clientPackage);
        Long fromPackage = book(holder, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)),
                "IN_PERSON", clientPackage, null, false);
        String code = sessionCode(fromPackage);
        // A one-off session code stays refused.
        Long oneOffClient = fixtures.client();
        Long other = book(oneOffClient, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(13, 0)),
                "IN_PERSON", null, "VISA", false);
        String oneOffCode = sessionCode(other);
        suspend(coachUser(coach));
        String token = fixtures.tokenForCoach(coach);

        assertThat(get(STATUS, token).body()).contains("\"scannerEnabled\":true");
        HttpReply reply = scan(token, payloadOf(code));
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(reply.body()).contains("\"status\":\"VALID\"").contains("\"purpose\":\"SESSION\"");
        assertThat(credentialStatus(code)).isEqualTo("USED");
        // The scan marks it attended and takes nothing (phase_bs): the session
        // comes off when the coach completes it, once reinstated.
        assertThat(jdbc.queryForObject("SELECT sessions_remaining FROM client_packages WHERE id = ?",
                Integer.class, clientPackage)).isEqualTo(remaining);
        assertThat(jdbc.queryForObject("SELECT attended_at IS NOT NULL FROM bookings WHERE id = ?",
                Boolean.class, fromPackage)).isTrue();

        // The cash one was cancelled by the cascade: refused, whatever the reason.
        assertThat(scan(token, payloadOf(oneOffCode)).body()).doesNotContain("\"status\":\"VALID\"");
    }

    // ── 3. a suspended gym assigns a package session ──────────────────────

    @Test
    @DisplayName("suspended gym: lists its package sessions awaiting a coach, moves one to another coach's in-person slot, confirms another; a paid one is refused")
    void suspendedGymMovesPackageSession() {
        Long gym = fixtures.gym();
        Long coachA = fixtures.coach();
        Long coachB = fixtures.coach();
        fixtures.affiliate(coachA, gym);
        fixtures.affiliate(coachB, gym);
        Long holder = fixtures.client();
        Long clientPackage = buyPackage(holder, fixtures.coachPackage(coachA, PRICE, PackageDelivery.IN_PERSON));
        Long toMove = book(holder, fixtures.slot(coachA, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)),
                "IN_PERSON", clientPackage, null, true);
        Long toConfirm = book(holder, fixtures.slot(coachA, 1, DeliveryMode.IN_PERSON, LocalTime.of(11, 0)),
                "IN_PERSON", clientPackage, null, true);
        Long target = fixtures.slot(coachB, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
        // A paid online one, which the gym's suspension does not cancel.
        Long payer = fixtures.client();
        priceOnline(coachA);
        Long paid = book(payer, fixtures.slot(coachA, 1, DeliveryMode.ONLINE, LocalTime.of(15, 0)),
                "ONLINE", null, "VISA", true);
        fixtures.slot(coachB, 1, DeliveryMode.ONLINE, LocalTime.of(15, 0));
        suspend(gymManager(gym));
        assertThat(bookingStatus(paid)).isEqualTo("CONFIRMED");
        String token = fixtures.tokenForGymManager(gym);

        var listed = get("/api/bookings/gym/" + gym + "/pending-assignments", token);
        assertThat(listed.status()).as(listed.body()).isEqualTo(200);
        assertThat(listed.body()).contains("\"id\":" + toMove + ",").contains("\"id\":" + toConfirm + ",")
                .doesNotContain("\"id\":" + paid + ",");
        var coaches = get("/api/gyms/" + gym + "/coaches", token);
        assertThat(coaches.status()).as(coaches.body()).isEqualTo(200);

        var moved = patch("/api/bookings/" + toMove + "/reassign-coach", token, "{\"coachProfileId\":" + coachB + "}");
        assertThat(moved.status()).as(moved.body()).isEqualTo(200);
        assertThat(jdbc.queryForMap("SELECT coach_profile_id, availability_slot_id, coach_assignment_pending "
                + "FROM bookings WHERE id = ?", toMove))
                .containsEntry("coach_profile_id", coachB)
                .containsEntry("availability_slot_id", target)
                .containsEntry("coach_assignment_pending", false);

        var confirmed = patch("/api/bookings/" + toConfirm + "/confirm-assignment", token, "{}");
        assertThat(confirmed.status()).as(confirmed.body()).isEqualTo(200);

        // Not a package session: still nothing for a suspended gym.
        var refused = patch("/api/bookings/" + paid + "/reassign-coach", token, "{\"coachProfileId\":" + coachB + "}");
        assertThat(refused.status()).as(refused.body()).isEqualTo(409);
        assertThat(patch("/api/bookings/" + paid + "/confirm-assignment", token, "{}").status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT coach_profile_id FROM bookings WHERE id = ?", Long.class, paid))
                .isEqualTo(coachA);
        // And the rest of the gym's app stays shut.
        assertThat(get("/api/gyms/" + gym, token).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("a session booked before the package expired still redeems, and its completion takes the session it reserved")
    void sessionBookedInTimeSurvivesThePackageExpiring() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long client = fixtures.client();
        Long clientPackage = buyPackage(client, fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON));
        Long booking = book(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)),
                "IN_PERSON", clientPackage, null, false);
        String code = sessionCode(booking);
        // A counted package, so "took the session it reserved" is observable.
        jdbc.update("UPDATE client_packages SET sessions_remaining = 4 WHERE id = ?", clientPackage);

        // The package runs out between the booking and the session.
        jdbc.update("UPDATE client_packages SET expires_at = now() - interval '1 day' WHERE id = ?", clientPackage);

        assertThat(scan(fixtures.tokenForCoach(coach), payloadOf(code)).body())
                .as("a session the client booked while the package was live is honoured")
                .contains("\"status\":\"VALID\"");
        assertThat(credentialStatus(code)).isEqualTo("USED");
        assertThat(jdbc.queryForObject("SELECT sessions_remaining FROM client_packages WHERE id = ?",
                Integer.class, clientPackage)).as("the scan takes nothing").isEqualTo(4);
        assertThat(patch("/api/bookings/" + booking + "/complete", fixtures.tokenForCoach(coach), null).status())
                .isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT sessions_remaining FROM client_packages WHERE id = ?",
                Integer.class, clientPackage)).as("completion takes the session it had reserved").isEqualTo(3);

        // What the expiry does stop: taking another one on the same package.
        assertThat(post("/api/users/" + clientUser(client) + "/packages/" + clientPackage + "/pass",
                fixtures.tokenForClient(client), null, "{}").body()).contains("expired");
    }
}
