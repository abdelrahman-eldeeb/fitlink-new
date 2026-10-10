package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.fitness.provider.MockWhoopProvider;
import com.example.fitlink.fitness.provider.ProviderCallException;
import com.example.fitlink.fitness.provider.WhoopMapper;
import com.example.fitlink.fitness.service.WhoopWebhookService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * My Health end to end against the DEV_ONLY mock WHOOP (phase_cg): connect →
 * first import → the client's own view in every state, the coach's view under
 * the access rule (owner, 2026-10-08), disconnect, and WHOOP's webhooks.
 *
 * <p>The coach rule under test: a session with the coach still ahead, or a
 * live package with them — AND the client's sharing switch on (off by
 * default). Everything else is 404, including the rule that opens the rest of
 * a client's record (a completed session).
 */
class MyHealthIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Autowired private MockWhoopProvider mock;
    @Autowired private WhoopWebhookService webhooks;
    @Autowired private BookingService bookingService;
    @Autowired private com.example.fitlink.common.util.RateLimiter rateLimiter;

    @BeforeEach
    void fresh() {
        mock.reset();
        rateLimiter.clearPrefix("fitness:");
    }

    private record Client(Long profileId, Long userId, String token) {
        String member() { return String.valueOf(MockWhoopProvider.MEMBER_BASE + userId); }
    }

    private Client client() {
        Long profile = fixtures.client();
        Long user = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, profile);
        return new Client(profile, user, fixtures.tokenForClient(profile));
    }

    /** The API leaves nulls out (non_null inclusion): absent and null are one answer. */
    private static boolean absent(JsonNode node, String field) {
        return node.get(field) == null || node.get(field).isNull();
    }

    private static JsonNode json(HttpReply r) {
        try { return JSON.readTree(r.body()); } catch (Exception e) { throw new AssertionError(r.body(), e); }
    }

    private HttpReply call(String method, String path, String token, String body, Map<String, String> headers) {
        try {
            var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(body));
            if (token != null) b.header("Authorization", "Bearer " + token);
            headers.forEach(b::header);
            var r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Connect as the app does: start, the browser lands on the callback, the signed-in app completes. */
    private String connect(Client c) throws Exception {
        return connect(c, null);
    }

    /** @param asMember a different mock WHOOP member than the client's own (DEV_ONLY mock trusts the code). */
    private String connect(Client c, String asMember) throws Exception {
        HttpReply start = post("/api/fitness/whoop/connect", c.token(), null, "{}");
        assertThat(start.status()).as(start.body()).isEqualTo(200);
        String url = json(start).get("authorizationUrl").asText();
        if (asMember != null) url = url.replace("code=mock." + c.member() + ".", "code=mock." + asMember + ".");
        assertThat(url).contains("/api/fitness/whoop/callback?code=mock.");
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + url.substring(url.indexOf("/api/")))).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(302);
        URI back = URI.create(r.headers().firstValue("Location").orElseThrow());
        assertThat(back.getPath()).isEqualTo("/client/health");
        Map<String, String> q = new HashMap<>();
        for (String kv : back.getRawQuery().split("&")) {
            String[] p = kv.split("=", 2);
            q.put(p[0], java.net.URLDecoder.decode(p[1], StandardCharsets.UTF_8));
        }
        assertThat(q).containsEntry("provider", "WHOOP").containsEntry("status", "authorized");
        HttpReply done = post("/api/fitness/whoop/complete", c.token(), null,
                JSON.writeValueAsString(Map.of("code", q.get("code"), "state", q.get("state"))));
        assertThat(done.status()).as(done.body()).isEqualTo(200);
        return json(done).get("status").asText();
    }

    private JsonNode mine(Client c) {
        HttpReply r = httpGet("/api/fitness/health", c.token());
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return json(r);
    }

    private void share(Client c, boolean on) {
        HttpReply r = call("PUT", "/api/fitness/health/sharing", c.token(), "{\"shareWithCoaches\":" + on + "}", Map.of());
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private HttpReply asCoach(Long coach, Client c) {
        return httpGet("/api/clients/" + c.profileId() + "/health/wearable", fixtures.tokenForCoach(coach));
    }

    private Long book(Client c, Long coach) {
        Long slot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                c.profileId(), slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();
    }

    private Long livePackage(Client c, Long coach) {
        Long coachPackage = fixtures.coachPackage(coach, new BigDecimal("1000.00"));
        return jdbc.queryForObject("""
                INSERT INTO client_packages (client_profile_id, coach_package_id, coach_profile_id, sessions_remaining,
                    expires_at, purchased_at, price_paid, coach_assignment_pending, payment_method,
                    payment_confirmation_status)
                VALUES (?, ?, ?, 4, now() + interval '30 day', now(), 1000, false, 'VISA', 'CONFIRMED') RETURNING id
                """, Long.class, c.profileId(), coachPackage, coach);
    }

    private int days(Client c) {
        return jdbc.queryForObject("SELECT count(*) FROM health_days WHERE user_id = ?", Integer.class, c.userId());
    }

    // ── authentication and the client's own view ────────────────────────────

    @Test
    @DisplayName("Unauthenticated callers reach no health data")
    void unauthenticated() {
        Client c = client();
        assertThat(httpGet("/api/fitness/health", null).status()).isEqualTo(401);
        assertThat(httpGet("/api/clients/" + c.profileId() + "/health/wearable", null).status()).isEqualTo(401);
        assertThat(post("/api/fitness/whoop/sync", null, null, "{}").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Not connected: NOT_CONNECTED, nothing invented, sharing off, the DEV mock labelled")
    void notConnected() {
        JsonNode h = mine(client());
        assertThat(h.get("status").asText()).isEqualTo("NOT_CONNECTED");
        assertThat(h.get("available").asBoolean()).isTrue();
        assertThat(h.get("mock").asBoolean()).isTrue();
        assertThat(h.get("shareWithCoaches").asBoolean()).isFalse();
        assertThat(absent(h, "snapshot")).isTrue();
        assertThat(h.get("recentDays")).isEmpty();
    }

    @Test
    @DisplayName("Connected: the first import stores the days; the snapshot is WHOOP's numbers, naps left out, no tokens")
    void connectedAndSynced() throws Exception {
        Client c = client();
        assertThat(connect(c)).isEqualTo("connected");
        assertThat(days(c)).isEqualTo(14);

        HttpReply r = httpGet("/api/fitness/health", c.token());
        JsonNode h = json(r);
        assertThat(h.get("status").asText()).isEqualTo("SYNCED");
        assertThat(h.get("shareWithCoaches").asBoolean()).as("off until the client turns it on").isFalse();
        JsonNode s = h.get("snapshot");
        assertThat(s.get("recoveryScore").asInt()).isBetween(0, 100);
        assertThat(s.get("hrvRmssdMs").asDouble()).isPositive();
        assertThat(s.get("restingHeartRate").asInt()).isPositive();
        assertThat(s.get("sleepDurationMs").asLong()).isGreaterThan(6L * 3_600_000);   // the night, not a 33-min nap
        assertThat(s.get("sleepPerformancePercent").asDouble()).isPositive();
        assertThat(s.get("dayStrain").asDouble()).isPositive();
        assertThat(s.get("strainDayOngoing").asBoolean()).isTrue();
        assertThat(s.get("lastWorkout").get("sportName").asText()).isNotBlank();
        assertThat(s.get("stale").asBoolean()).isFalse();
        assertThat(h.get("recentDays")).hasSize(7);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_workouts WHERE user_id = ?", Integer.class,
                c.userId())).isEqualTo(6);

        String stored = jdbc.queryForObject("SELECT access_token_encrypted FROM fitness_connections WHERE user_id = ?",
                String.class, c.userId());
        assertThat(stored).doesNotStartWith("mock-whoop-access");   // ciphertext only
        assertThat(r.body()).doesNotContain("mock-whoop", "access", "refresh", c.member());
    }

    @Test
    @DisplayName("Refresh is idempotent: a second sync updates the same rows")
    void refresh() throws Exception {
        Client c = client();
        connect(c);
        HttpReply r = post("/api/fitness/whoop/sync", c.token(), null, "{}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(json(r).get("status").asText()).isEqualTo("SYNCED");
        assertThat(days(c)).isEqualTo(14);
    }

    @Test
    @DisplayName("Two refreshes at once spend WHOOP's rotating refresh token once: the connection stays healthy")
    void concurrentRefresh() throws Exception {
        Client c = client();
        connect(c);
        jdbc.update("UPDATE fitness_connections SET token_expires_at = now() - interval '1 minute' WHERE user_id = ?",
                c.userId());
        var attempts = race(2, () -> post("/api/fitness/whoop/sync", c.token(), null, "{}").status());
        assertThat(attempts).allSatisfy(a -> assertThat(a.value()).isEqualTo(200));
        assertThat(jdbc.queryForObject("SELECT needs_reauth FROM fitness_connections WHERE user_id = ?",
                Boolean.class, c.userId())).isFalse();
        assertThat(mine(c).get("status").asText()).isEqualTo("SYNCED");
    }

    @Test
    @DisplayName("Expired grant: the refresh is refused → TOKEN_EXPIRED; stored data still shows; reconnect heals it")
    void tokenExpired() throws Exception {
        Client c = client();
        connect(c);
        mock.expireGrant(c.member());
        jdbc.update("UPDATE fitness_connections SET token_expires_at = now() - interval '1 minute' WHERE user_id = ?",
                c.userId());
        assertThat(post("/api/fitness/whoop/sync", c.token(), null, "{}").status()).isEqualTo(409);
        JsonNode h = mine(c);
        assertThat(h.get("status").asText()).isEqualTo("TOKEN_EXPIRED");
        assertThat(absent(h, "snapshot")).isFalse();

        assertThat(connect(c)).isEqualTo("connected");
        assertThat(mine(c).get("status").asText()).isEqualTo("SYNCED");
    }

    @Test
    @DisplayName("Revoked in the WHOOP app: a live token is refused → REVOKED")
    void revoked() throws Exception {
        Client c = client();
        connect(c);
        mock.revokeMember(c.member());
        assertThat(post("/api/fitness/whoop/sync", c.token(), null, "{}").status()).isEqualTo(409);
        assertThat(mine(c).get("status").asText()).isEqualTo("REVOKED");
    }

    @Test
    @DisplayName("WHOOP down: API_ERROR, stored data still shown, and the rest of FitLink is untouched")
    void apiFailure() throws Exception {
        Client c = client();
        connect(c);
        Long coach = fixtures.coach();
        livePackage(c, coach);
        share(c, true);
        mock.failNext(ProviderCallException.Kind.UNAVAILABLE);

        assertThat(post("/api/fitness/whoop/sync", c.token(), null, "{}").status()).isEqualTo(409);
        JsonNode h = mine(c);
        assertThat(h.get("status").asText()).isEqualTo("API_ERROR");
        assertThat(h.get("lastSyncError").asText()).isEqualTo("UNAVAILABLE");
        assertThat(absent(h, "snapshot")).isFalse();
        // The profile, the coach's view of it and their My Health all still load.
        assertThat(httpGet("/api/clients/" + c.profileId(), c.token()).status()).isEqualTo(200);
        assertThat(httpGet("/api/clients/" + c.profileId(), fixtures.tokenForCoach(coach)).status()).isEqualTo(200);
        assertThat(asCoach(coach, c).status()).isEqualTo(200);

        mock.failNext(ProviderCallException.Kind.RATE_LIMITED);
        assertThat(post("/api/fitness/whoop/sync", c.token(), null, "{}").status()).isEqualTo(429);
    }

    @Test
    @DisplayName("No data at WHOOP: NO_DATA, no snapshot")
    void noData() throws Exception {
        Client c = client();
        mock.setEmpty(c.member(), true);
        connect(c);
        JsonNode h = mine(c);
        assertThat(h.get("status").asText()).isEqualTo("NO_DATA");
        assertThat(absent(h, "snapshot")).isTrue();
    }

    @Test
    @DisplayName("Disconnect revokes at WHOOP and deletes every stored health row (owner, 2026-09-26)")
    void disconnect() throws Exception {
        Client c = client();
        connect(c);
        Long coach = fixtures.coach();
        livePackage(c, coach);
        share(c, true);
        assertThat(delete("/api/fitness/whoop", c.token()).status()).isEqualTo(204);

        assertThat(days(c)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_workouts WHERE user_id = ?", Integer.class,
                c.userId())).isZero();
        assertThat(mine(c).get("status").asText()).isEqualTo("NOT_CONNECTED");
        assertThat(json(asCoach(coach, c)).get("status").asText()).isEqualTo("NOT_AVAILABLE");
        // Revoked at "WHOOP": the old grant cannot be used again.
        assertThat(connect(c)).isEqualTo("connected");
        assertThat(mine(c).get("shareWithCoaches").asBoolean()).as("a new connection starts private").isFalse();
    }

    @Test
    @DisplayName("Reconnecting a different WHOOP account drops the old account's data and turns sharing off")
    void reconnectOtherAccount() throws Exception {
        Client c = client();
        connect(c);
        share(c, true);
        String oldCycle = jdbc.queryForObject("SELECT source_cycle_id FROM health_days WHERE user_id = ? LIMIT 1",
                String.class, c.userId());
        String other = String.valueOf(MockWhoopProvider.MEMBER_BASE + 800_000 + c.userId());
        mock.setEmpty(other, true);
        assertThat(connect(c, other)).isEqualTo("connected");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_days WHERE user_id = ? AND source_cycle_id = ?",
                Integer.class, c.userId(), oldCycle)).isZero();
        assertThat(mine(c).get("shareWithCoaches").asBoolean()).isFalse();
        // The same account again keeps the client's choice.
        share(c, true);
        assertThat(connect(c, other)).isEqualTo("connected");
        assertThat(mine(c).get("shareWithCoaches").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("While the connection needs reconnecting, coaches see nothing; the client still sees their last data")
    void brokenGrantHidesFromCoaches() throws Exception {
        Client c = client();
        connect(c);
        share(c, true);
        Long coach = fixtures.coach();
        livePackage(c, coach);
        assertThat(json(asCoach(coach, c)).get("status").asText()).isEqualTo("AVAILABLE");
        mock.revokeMember(c.member());
        post("/api/fitness/whoop/sync", c.token(), null, "{}");
        assertThat(json(asCoach(coach, c)).get("status").asText()).isEqualTo("NOT_AVAILABLE");
        assertThat(absent(mine(c), "snapshot")).isFalse();
    }

    @Test
    @DisplayName("Sharing can only be set while connected, and only on your own account")
    void sharingOwnOnly() throws Exception {
        Client c = client();
        assertThat(call("PUT", "/api/fitness/health/sharing", c.token(), "{\"shareWithCoaches\":true}", Map.of())
                .status()).isEqualTo(409);
        connect(c);
        share(c, true);
        assertThat(mine(c).get("shareWithCoaches").asBoolean()).isTrue();
        // A coach token cannot reach the client-only routes at all.
        assertThat(httpGet("/api/fitness/health", fixtures.tokenForCoach(fixtures.coach())).status()).isEqualTo(403);
    }

    // ── who else may see it ─────────────────────────────────────────────────

    @Test
    @DisplayName("A client sees only their own: another client's data is not reachable by any route")
    void otherClient() throws Exception {
        Client a = client(), b = client();
        connect(a);
        assertThat(mine(b).get("status").asText()).isEqualTo("NOT_CONNECTED");
        assertThat(httpGet("/api/clients/" + a.profileId() + "/health/wearable", b.token()).status()).isEqualTo(403);
        assertThat(httpGet("/api/fitness/health?userId=" + a.userId(), b.token()).status()).isIn(200, 403, 404);
        assertThat(httpGet("/api/fitness/health?userId=" + a.userId(), b.token()).body()).doesNotContain("recoveryScore\":");
    }

    @Test
    @DisplayName("Individual session still ahead: the coach sees it — once the client shares")
    void upcomingSession() throws Exception {
        Client c = client();
        connect(c);
        Long coach = fixtures.coach();
        book(c, coach);

        HttpReply notShared = asCoach(coach, c);
        assertThat(notShared.status()).as(notShared.body()).isEqualTo(200);
        assertThat(json(notShared).get("status").asText()).isEqualTo("NOT_AVAILABLE");
        assertThat(absent(json(notShared), "snapshot")).isTrue();

        share(c, true);
        HttpReply r = asCoach(coach, c);
        JsonNode h = json(r);
        assertThat(h.get("status").asText()).isEqualTo("AVAILABLE");
        assertThat(absent(h, "lastSyncedAt")).isFalse();
        assertThat(absent(h.get("snapshot"), "recoveryScore")).isFalse();
        assertThat(r.body()).doesNotContain("mock-whoop", "token", c.member(), "shareWithCoaches", "recentDays");
        assertThat(r.body()).doesNotContain("needsReauth", "scopes");
    }

    @Test
    @DisplayName("The session over, cancelled or completed: nothing — even though a completed one opens the rest of the record")
    void sessionNoLongerAhead() throws Exception {
        Client c = client();
        connect(c);
        share(c, true);

        Long cancelledCoach = fixtures.coach();
        Long cancelled = book(c, cancelledCoach);
        jdbc.update("UPDATE bookings SET status = 'CANCELLED' WHERE id = ?", cancelled);
        assertThat(asCoach(cancelledCoach, c).status()).isEqualTo(404);

        Long doneCoach = fixtures.coach();
        Long done = book(c, doneCoach);
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", done);
        assertThat(httpGet("/api/clients/" + c.profileId(), fixtures.tokenForCoach(doneCoach)).status())
                .as("the general rule lets this coach in").isEqualTo(200);
        assertThat(asCoach(doneCoach, c).status()).as("My Health's does not").isEqualTo(404);

        Long lateCoach = fixtures.coach();
        Long passed = book(c, lateCoach);
        jdbc.update("UPDATE bookings SET scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 minute' WHERE id = ?", passed);
        assertThat(asCoach(lateCoach, c).status()).as("CONFIRMED but already ended").isEqualTo(404);
    }

    @Test
    @DisplayName("Package: the coach of a live package sees it; used up, expired or another coach's package gives nothing")
    void packages() throws Exception {
        Client c = client();
        connect(c);
        share(c, true);
        Long coach = fixtures.coach();
        Long pkg = livePackage(c, coach);
        assertThat(json(asCoach(coach, c)).get("status").asText()).isEqualTo("AVAILABLE");

        jdbc.update("UPDATE client_packages SET sessions_remaining = 0 WHERE id = ?", pkg);
        assertThat(asCoach(coach, c).status()).isEqualTo(404);
        jdbc.update("UPDATE client_packages SET sessions_remaining = 2, expires_at = now() - interval '1 day' WHERE id = ?", pkg);
        assertThat(asCoach(coach, c).status()).isEqualTo(404);
        jdbc.update("UPDATE client_packages SET expires_at = NULL, payment_confirmation_status = 'PENDING' WHERE id = ?", pkg);
        assertThat(asCoach(coach, c).status()).isEqualTo(404);

        // A package session: the booking on the package counts like any session ahead.
        Long other = fixtures.coach();
        Long otherPkg = livePackage(c, other);
        Long booking = book(c, other);
        jdbc.update("UPDATE bookings SET client_package_id = ? WHERE id = ?", otherPkg, booking);
        jdbc.update("UPDATE client_packages SET sessions_remaining = 0 WHERE id = ?", otherPkg);
        assertThat(json(asCoach(other, c)).get("status").asText()).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("Unrelated coach, a coach changing the id, gym, admin: all refused")
    void everyoneElse() throws Exception {
        Client c = client(), stranger = client();
        connect(c);
        connect(stranger);
        share(c, true);
        share(stranger, true);
        Long coach = fixtures.coach();
        livePackage(c, coach);

        assertThat(asCoach(fixtures.coach(), c).status()).as("unrelated coach").isEqualTo(404);
        assertThat(asCoach(coach, stranger).status()).as("authorised for c, asks for another id").isEqualTo(404);
        assertThat(httpGet("/api/clients/999999999/health/wearable", fixtures.tokenForCoach(coach)).status()).isEqualTo(404);
        assertThat(httpGet("/api/clients/abc/health/wearable", fixtures.tokenForCoach(coach)).status()).isIn(400, 404);

        Long gym = fixtures.gym();
        assertThat(httpGet("/api/clients/" + c.profileId() + "/health/wearable", fixtures.tokenForGymManager(gym))
                .status()).isEqualTo(403);
        assertThat(httpGet("/api/clients/" + c.profileId() + "/health/wearable", fixtures.adminToken()).status())
                .as("admin sees connection health only, never the numbers").isEqualTo(404);
    }

    // ── WHOOP's webhooks ────────────────────────────────────────────────────

    private HttpReply webhook(String body, String timestamp, String signature) {
        Map<String, String> h = new HashMap<>();
        if (timestamp != null) h.put("X-WHOOP-Signature-Timestamp", timestamp);
        if (signature != null) h.put("X-WHOOP-Signature", signature);
        return call("POST", "/api/fitness/whoop/webhook", null, body, h);
    }

    private HttpReply signed(String body) {
        String ts = String.valueOf(System.currentTimeMillis());
        return webhook(body, ts, WhoopMapper.sign(MockWhoopProvider.MOCK_WEBHOOK_SECRET, ts,
                body.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("Webhook: unsigned, mis-signed or stale deliveries are refused before anything is stored")
    void webhookTrust() throws Exception {
        Client c = client();
        connect(c);
        String body = "{\"user_id\":" + c.member() + ",\"id\":\"" + UUID.randomUUID()
                + "\",\"type\":\"workout.deleted\",\"trace_id\":\"t-1\"}";
        String now = String.valueOf(System.currentTimeMillis());
        assertThat(webhook(body, null, null).status()).isEqualTo(401);
        assertThat(webhook(body, now, WhoopMapper.sign("not-the-secret", now, body.getBytes())).status()).isEqualTo(401);
        String old = String.valueOf(System.currentTimeMillis() - 10 * 60_000);
        assertThat(webhook(body, old, WhoopMapper.sign(MockWhoopProvider.MOCK_WEBHOOK_SECRET, old, body.getBytes()))
                .status()).as("a replay of an old delivery").isEqualTo(401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_webhook_events WHERE provider = 'WHOOP'",
                Integer.class)).isZero();
        assertThat(signed("{\"user_id\":1,\"type\":\"nope\"}").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Webhook: a retry (same trace id) is stored once; deletes apply to the member's own rows; strangers are ignored")
    void webhookEvents() throws Exception {
        Client c = client();
        connect(c);
        String workout = jdbc.queryForObject("SELECT source_workout_id FROM health_workouts WHERE user_id = ? LIMIT 1",
                String.class, c.userId());
        String body = "{\"user_id\":" + c.member() + ",\"id\":\"" + workout
                + "\",\"type\":\"workout.deleted\",\"trace_id\":\"trace-abc\"}";
        assertThat(signed(body).status()).isEqualTo(204);
        assertThat(signed(body).status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_webhook_events WHERE trace_id = 'trace-abc'",
                Integer.class)).isEqualTo(1);
        webhooks.processPending();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_workouts WHERE user_id = ? AND source_workout_id = ?",
                Integer.class, c.userId(), workout)).isZero();

        // sleep.deleted: the night and its recovery leave that day; the day's strain stays.
        String sleep = jdbc.queryForObject("SELECT source_sleep_id FROM health_days WHERE user_id = ? "
                + "ORDER BY cycle_start DESC LIMIT 1", String.class, c.userId());
        signed("{\"user_id\":" + c.member() + ",\"id\":\"" + sleep + "\",\"type\":\"sleep.deleted\",\"trace_id\":\"t-s\"}");
        webhooks.processPending();
        var day = jdbc.queryForMap("SELECT recovery_score, sleep_duration_ms, day_strain FROM health_days "
                + "WHERE user_id = ? ORDER BY cycle_start DESC LIMIT 1", c.userId());
        assertThat(day.get("recovery_score")).isNull();
        assertThat(day.get("sleep_duration_ms")).isNull();
        assertThat(day.get("day_strain")).isNotNull();

        // A member nobody connected: accepted (so WHOOP stops retrying) and stored nowhere.
        assertThat(signed("{\"user_id\":123456789,\"id\":\"x-1\",\"type\":\"sleep.updated\",\"trace_id\":\"t-x\"}")
                .status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_webhook_events WHERE trace_id = 't-x'",
                Integer.class)).isZero();

        // updated → a re-read from WHOOP (here: a workout recorded just now).
        String added = mock.addWorkout(c.member());
        signed("{\"user_id\":" + c.member() + ",\"id\":\"" + added + "\",\"type\":\"workout.updated\",\"trace_id\":\"t-u\"}");
        webhooks.processPending();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_workouts WHERE user_id = ? AND source_workout_id = ?",
                Integer.class, c.userId(), added)).isEqualTo(1);
    }
}
