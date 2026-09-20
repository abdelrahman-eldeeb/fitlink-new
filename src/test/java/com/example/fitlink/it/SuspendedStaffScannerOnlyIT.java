package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decision 2026-09-19: a suspended coach or gym has no access to anything
 * but the QR scanner, and the scanner only serves clients' existing packages
 * (coach) or memberships (gym). With none of those left, the scanner is off
 * too.
 *
 * <p>So a suspended coach or gym manager signs in — a suspended client does
 * too since 2026-09-20, to appeal only (SuspensionAppealIT) — into a session that reaches sign-out, its own sessions, its
 * account status and {@code POST /api/qr/verify}, and nothing else. At the
 * scanner a package or membership pass redeems as usual: the client's points
 * are the client's, and the money stays held for admin as PAYEE_SUSPENDED.
 * Session and class codes are refused and left live. Reinstating gives
 * everything back on the same session.
 *
 * <p>Suspended by SQL, like the other suspension ITs, so what is under test is
 * this rule and not the suspension cascade (which another change owns).
 * Packages and memberships are bought and their passes drawn while the party
 * is still active, for the same reason.
 */
class SuspendedStaffScannerOnlyIT extends IntegrationTestBase {

    private static final String VERIFY = "/api/qr/verify";
    private static final String STATUS = "/api/auth/account-status";
    private static final String PASSWORD = "Suspended-IT-1";

    @Autowired private QrCredentialService credentialService;
    @Autowired private QrCredentialRepository credentialRepository;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private BookingService bookingService;
    @Autowired private PasswordEncoder passwordEncoder;

    @BeforeEach
    void freshLimiter() {
        // A singleton that outlives the truncation, and ids restart at 1.
        rateLimiter.clear();
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private Long coachUser(Long coach) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
    }

    private Long gymManager(Long gym) {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
    }

    private Long clientUser(Long client) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
    }

    private void suspend(Long userId) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED', suspension_reason = 'IT reason', "
                + "suspended_until = now() + interval '7 days' WHERE id = ?", userId);
    }

    private void reinstate(Long userId) {
        jdbc.update("UPDATE users SET status = 'ACTIVE', suspension_reason = NULL, suspended_until = NULL "
                + "WHERE id = ?", userId);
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

    /** A real password sign-in, so the test covers the door and not only the session. */
    private HttpReply signIn(Long userId) {
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwordEncoder.encode(PASSWORD), userId);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
        return post("/api/auth/login/password", null, null,
                "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
    }

    private static String field(String json, String name) {
        var m = java.util.regex.Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
        assertThat(m.find()).as("%s in %s", name, json).isTrue();
        return m.group(1);
    }

    private HttpReply scan(String bearer, String payload) {
        return post(VERIFY, bearer, null, "{\"token\":\"" + payload + "\"}");
    }

    private String payloadOf(String publicId) {
        return inTransaction(() -> QrPayload.of(credentialService.rawTokenFor(
                credentialRepository.findByPublicId(UUID.fromString(publicId)).orElseThrow())));
    }

    private String credentialStatus(String publicId) {
        return jdbc.queryForObject("SELECT status FROM qr_credentials WHERE public_id = ?::uuid",
                String.class, publicId);
    }

    /** A package bought by card — the money parks in admin credit, HELD. */
    private Long buyPackage(Long client, Long coach) {
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        HttpReply bought = post("/api/client-packages/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}");
        assertThat(bought.status()).as(bought.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_packages WHERE client_profile_id = ? "
                + "AND coach_package_id = ?", Long.class, client, pkg);
    }

    private Long buyMembership(Long client, Long gym) {
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        HttpReply bought = post("/api/client-memberships/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}");
        assertThat(bought.status()).as(bought.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ? "
                + "AND membership_tier_id = ?", Long.class, client, tier);
    }

    /** The public id of the pass the client's screen shows now. */
    private String packagePass(Long client, Long clientPackage) {
        HttpReply drawn = post("/api/users/" + clientUser(client) + "/packages/" + clientPackage + "/pass",
                fixtures.tokenForClient(client), null, "{}");
        assertThat(drawn.status()).as(drawn.body()).isEqualTo(200);
        return field(drawn.body(), "publicId");
    }

    private String entryPass(Long client, Long membership) {
        HttpReply drawn = post("/api/users/" + clientUser(client) + "/memberships/" + membership + "/entry-pass",
                fixtures.tokenForClient(client), null, "{}");
        assertThat(drawn.status()).as(drawn.body()).isEqualTo(200);
        return field(drawn.body(), "publicId");
    }

    /** A one-to-one session booked by card, and the public id of its code. */
    private String sessionCode(Long client, Long coach) {
        Long booking = inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, fixtures.slot(coach, 1), "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();
        return jdbc.queryForObject("SELECT public_id::text FROM qr_credentials WHERE booking_id = ? "
                + "AND status = 'ACTIVE'", String.class, booking);
    }

    private String classCode(Long client, Long gym) {
        Long classId = fixtures.classSchedule(gym, 5);
        // Clear of the fixture slot's hour, which the same client may hold.
        jdbc.update("UPDATE class_schedules SET start_time = '15:00', end_time = '16:00' WHERE id = ?", classId);
        HttpReply registered = post("/api/classes/" + classId + "/registrations", fixtures.tokenForClient(client),
                null, "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"VISA\"}");
        assertThat(registered.status()).as(registered.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT q.public_id::text FROM qr_credentials q JOIN class_registrations r "
                + "ON r.id = q.class_registration_id WHERE r.class_schedule_id = ? AND r.client_profile_id = ?",
                String.class, classId, client);
    }

    // ── signing in ───────────────────────────────────────────────────────

    @Test
    @DisplayName("a suspended coach or gym signs in; a suspended client signs in without the scanner")
    void suspendedStaffSignIn() {
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        Long client = fixtures.client();
        for (Long user : new Long[] {coachUser(coach), gymManager(gym)}) {
            suspend(user);
            HttpReply signedIn = signIn(user);
            assertThat(signedIn.status()).as(signedIn.body()).isEqualTo(200);
            HttpReply me = get("/api/auth/me", field(signedIn.body(), "token"));
            assertThat(me.status()).as(me.body()).isEqualTo(200);
            assertThat(me.body()).contains("\"status\":\"SUSPENDED\"");
        }

        // A suspended client signs in too since 2026-09-20, but only to appeal —
        // no scanner (SuspensionAppealIT).
        suspend(clientUser(client));
        HttpReply clientSignIn = signIn(clientUser(client));
        assertThat(clientSignIn.status()).as(clientSignIn.body()).isEqualTo(200);
        String clientToken = field(clientSignIn.body(), "token");
        assertThat(get("/api/auth/me", clientToken).status()).isEqualTo(200);
        assertThat(scan(clientToken, QrPayload.PREFIX + "v1.junk.junk").status()).isEqualTo(403);
    }

    // ── nothing else ─────────────────────────────────────────────────────

    @Test
    @DisplayName("a suspended coach's session reaches sign-out, its sessions, its status and the scanner — nothing else")
    void suspendedCoachReachesNothingElse() {
        Long coach = fixtures.coach();
        Long user = coachUser(coach);
        suspend(user);
        String token = fixtures.tokenForCoach(coach);

        assertThat(get("/api/auth/me", token).status()).isEqualTo(200);
        assertThat(get("/api/auth/sessions", token).status()).isEqualTo(200);
        HttpReply status = get(STATUS, token);
        assertThat(status.status()).as(status.body()).isEqualTo(200);
        assertThat(status.body()).contains("\"suspended\":true").contains("\"reason\":\"IT reason\"")
                .contains("\"suspendedUntil\":\"").contains("\"scannerEnabled\":false");

        for (String path : new String[] {"/api/coaches/" + coach, "/api/coaches/" + coach + "/packages",
                "/api/coaches/" + coach + "/payouts/waiting", "/api/bookings/coach/" + coach,
                "/api/coaches/search", "/api/session-types", "/api/users/" + user + "/appeals/latest"}) {
            assertThat(get(path, token).status()).as("GET " + path).isEqualTo(403);
        }
        HttpReply write = post("/api/coaches/" + coach + "/packages", token, null,
                "{\"name\":\"x\",\"packageType\":\"TIME_BASED\",\"durationDays\":30,\"price\":100}");
        assertThat(write.status()).as(write.body()).isEqualTo(403);
        assertThat(patch("/api/users/" + user, token, "{\"fullName\":\"Renamed\"}").status()).isEqualTo(403);

        // Signing out works, and ends the session.
        assertThat(post("/api/auth/logout", token, null, "{}").status()).isEqualTo(204);
        assertThat(get("/api/auth/me", token).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("a suspended gym's session is held to the same short list")
    void suspendedGymReachesNothingElse() {
        Long gym = fixtures.gym();
        suspend(gymManager(gym));
        String token = fixtures.tokenForGymManager(gym);

        assertThat(get(STATUS, token).status()).isEqualTo(200);
        for (String path : new String[] {"/api/gyms/" + gym, "/api/gyms/" + gym + "/classes",
                "/api/gyms/" + gym + "/payouts/waiting", "/api/gyms/manager/" + gymManager(gym)}) {
            assertThat(get(path, token).status()).as("GET " + path).isEqualTo(403);
        }
        assertThat(post("/api/auth/logout-all", token, null, "{}").status()).isEqualTo(204);
        assertThat(get(STATUS, token).status()).isEqualTo(401);
    }

    // ── the scanner, for existing packages and memberships ───────────────

    @Test
    @DisplayName("a suspended coach redeems a client's package pass: the client gets the points, the money stays held")
    void suspendedCoachRedeemsPackagePass() {
        Long coach = fixtures.coach();
        Long client = fixtures.client();
        Long clientPackage = buyPackage(client, coach);
        String pass = packagePass(client, clientPackage);
        Long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?",
                Long.class, clientPackage);
        suspend(coachUser(coach));
        String token = fixtures.tokenForCoach(coach);

        assertThat(get(STATUS, token).body()).contains("\"scannerEnabled\":true");
        HttpReply reply = scan(token, payloadOf(pass));

        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(reply.body()).contains("\"status\":\"VALID\"").contains("\"purpose\":\"PACKAGE\"");
        assertThat(credentialStatus(pass)).isEqualTo("USED");
        assertThat(fixtures.loyaltyPoints(client)).as("the points are the client's").isPositive();
        // The money: still in admin credit, and not sendable while the coach is suspended.
        assertThat(jdbc.queryForObject("SELECT settlement_status FROM payments WHERE id = ?",
                String.class, paymentId)).isEqualTo("HELD");
        assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(BigDecimal.ZERO);
        String admin = fixtures.adminToken();
        assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", admin, null, "{}").status())
                .isEqualTo(409);
        assertThat(get("/api/admin/payouts", admin).body()).contains("\"status\":\"PAYEE_SUSPENDED\"");
    }

    @Test
    @DisplayName("a suspended gym lets a member in on their entry pass: the client gets the points, the fee stays held")
    void suspendedGymRedeemsEntryPass() {
        Long gym = fixtures.gym();
        Long client = fixtures.client();
        Long membership = buyMembership(client, gym);
        String pass = entryPass(client, membership);
        suspend(gymManager(gym));
        String token = fixtures.tokenForGymManager(gym);

        assertThat(get(STATUS, token).body()).contains("\"scannerEnabled\":true");
        HttpReply reply = scan(token, payloadOf(pass));

        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(reply.body()).contains("\"status\":\"VALID\"").contains("\"purpose\":\"MEMBERSHIP\"");
        assertThat(credentialStatus(pass)).isEqualTo("USED");
        assertThat(fixtures.loyaltyPoints(client)).isPositive();
        assertThat(jdbc.queryForObject("SELECT settlement_status FROM client_memberships WHERE id = ?",
                String.class, membership)).isEqualTo("HELD");
        assertThat(jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym))
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(post("/api/admin/payouts/memberships/" + membership + "/send", fixtures.adminToken(), null,
                "{}").status()).isEqualTo(409);
    }

    @Test
    @DisplayName("while suspended, a session code (coach) or class code (gym) is refused and left live")
    void sessionAndClassCodesRefused() {
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        Long client = fixtures.client();
        // Both still have a client with something live, so the scanner is on.
        buyPackage(client, coach);
        buyMembership(client, gym);
        String session = sessionCode(client, coach);
        String classCode = classCode(client, gym);
        suspend(coachUser(coach));
        suspend(gymManager(gym));

        HttpReply coachScan = scan(fixtures.tokenForCoach(coach), payloadOf(session));
        assertThat(coachScan.status()).as(coachScan.body()).isEqualTo(200);
        assertThat(coachScan.body()).contains("\"status\":\"SUSPENDED_PASSES_ONLY\"");
        assertThat(credentialStatus(session)).isEqualTo("ACTIVE");

        HttpReply gymScan = scan(fixtures.tokenForGymManager(gym), payloadOf(classCode));
        assertThat(gymScan.body()).contains("\"status\":\"SUSPENDED_PASSES_ONLY\"");
        assertThat(credentialStatus(classCode)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("with no active package or membership client, the scanner is off: status says so and verify refuses")
    void noActiveClientsDisablesScanner() {
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        Long client = fixtures.client();
        String session = sessionCode(client, coach);
        // A membership that has run out is not a live one.
        Long membership = buyMembership(client, gym);
        jdbc.update("UPDATE client_memberships SET expires_at = now() - interval '1 day' WHERE id = ?", membership);
        suspend(coachUser(coach));
        suspend(gymManager(gym));
        String coachToken = fixtures.tokenForCoach(coach);
        String gymToken = fixtures.tokenForGymManager(gym);

        assertThat(get(STATUS, coachToken).body()).contains("\"scannerEnabled\":false");
        assertThat(get(STATUS, gymToken).body()).contains("\"scannerEnabled\":false");
        HttpReply refused = scan(coachToken, payloadOf(session));
        assertThat(refused.status()).as(refused.body()).isEqualTo(200);
        assertThat(refused.body()).contains("\"status\":\"SCANNER_DISABLED\"");
        assertThat(credentialStatus(session)).isEqualTo("ACTIVE");
        assertThat(scan(gymToken, QrPayload.PREFIX + "v1.junk.junk").body())
                .contains("\"status\":\"SCANNER_DISABLED\"");
    }

    // ── reinstated ───────────────────────────────────────────────────────

    @Test
    @DisplayName("reinstated, the same session has everything back, session codes included")
    void reinstatedGetsFullAccessBack() {
        Long coach = fixtures.coach();
        Long client = fixtures.client();
        String session = sessionCode(client, coach);
        suspend(coachUser(coach));
        String token = fixtures.tokenForCoach(coach);
        assertThat(get("/api/coaches/" + coach, token).status()).isEqualTo(403);

        reinstate(coachUser(coach));

        assertThat(get("/api/coaches/" + coach, token).status()).isEqualTo(200);
        assertThat(get("/api/bookings/coach/" + coach, token).status()).isEqualTo(200);
        assertThat(get(STATUS, token).body()).contains("\"suspended\":false").contains("\"scannerEnabled\":true");
        assertThat(scan(token, payloadOf(session)).body()).contains("\"status\":\"VALID\"");
        assertThat(credentialStatus(session)).isEqualTo("USED");
    }
}
