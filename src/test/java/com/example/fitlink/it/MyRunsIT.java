package com.example.fitlink.it;

import com.example.fitlink.fitness.provider.MockStravaProvider;
import com.example.fitlink.fitness.service.StravaWebhookService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * My Runs end to end against the mock Strava (phase_cf): connect → OAuth
 * callback → initial import → stored runs → list / detail / totals, and what
 * must survive: disconnect, reconnect, webhooks, revocation, another client.
 *
 * <p>Each client's mock athlete holds seven activities inside the default
 * 365-day window — six runs and a ride — plus one run 400 days old. So a
 * correct first import stores exactly six.
 */
class MyRunsIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient NO_REDIRECTS = HttpClient.newHttpClient();

    @Autowired private MockStravaProvider mock;
    @Autowired private StravaWebhookService webhooks;
    @Autowired private com.example.fitlink.common.util.RateLimiter rateLimiter;

    @BeforeEach
    void freshStrava() {
        mock.reset();
        rateLimiter.clearPrefix("fitness:");
    }

    private record Client(Long profileId, Long userId, String token) {
        String athlete() { return String.valueOf(MockStravaProvider.ATHLETE_BASE + userId); }
    }

    private Client client() {
        Long profile = fixtures.client();
        Long user = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, profile);
        return new Client(profile, user, fixtures.tokenForClient(profile));
    }

    private static JsonNode json(HttpReply r) {
        try { return JSON.readTree(r.body()); } catch (Exception e) { throw new AssertionError(r.body(), e); }
    }

    /** Connect as the user would: start, follow the consent URL to the
     *  callback, and let the signed-in app complete it. Returns the status. */
    private String connect(Client c) throws Exception {
        return complete(c, consentUrl(c));
    }

    private String consentUrl(Client c) {
        HttpReply start = post("/api/fitness/strava/connect", c.token(), null, "{}");
        assertThat(start.status()).as(start.body()).isEqualTo(200);
        String url = json(start).get("authorizationUrl").asText();
        assertThat(url).contains("/api/fitness/strava/callback?code=mock.");
        return url;
    }

    /** The browser lands on the callback (no session), which hands code and
     *  state back to the app; the app — signed in as {@code who} — completes. */
    private String complete(Client who, String consentUrl) throws Exception {
        URI callback = URI.create("http://localhost:" + port + consentUrl.substring(consentUrl.indexOf("/api/")));
        HttpResponse<String> r = NO_REDIRECTS.send(HttpRequest.newBuilder(callback).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(302);
        URI back = URI.create(r.headers().firstValue("Location").orElseThrow());
        assertThat(back.getPath()).isEqualTo("/client/health");
        java.util.Map<String, String> q = new java.util.HashMap<>();
        for (String kv : back.getRawQuery().split("&")) {
            String[] p = kv.split("=", 2);
            q.put(p[0], java.net.URLDecoder.decode(p[1], java.nio.charset.StandardCharsets.UTF_8));
        }
        assertThat(q).containsEntry("status", "authorized");
        // The callback itself connected nothing.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_connections WHERE user_id = ?",
                Integer.class, who.userId())).isZero();
        HttpReply done = post("/api/fitness/strava/complete", who.token(), null,
                JSON.writeValueAsString(java.util.Map.of("code", q.get("code"), "state", q.get("state"))));
        assertThat(done.status()).as(done.body()).isEqualTo(200);
        return json(done).get("status").asText();
    }

    private int storedRuns(Client c) {
        return jdbc.queryForObject("SELECT count(*) FROM runs WHERE user_id = ?", Integer.class, c.userId());
    }

    private JsonNode list(Client c) {
        HttpReply r = httpGet("/api/fitness/runs?size=50", c.token());
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return json(r);
    }

    private List<String> names(JsonNode page) {
        List<String> out = new ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get("name").asText()));
        return out;
    }

    private Long runId(Client c, String name) {
        return jdbc.queryForObject("SELECT id FROM runs WHERE user_id = ? AND name = ?", Long.class, c.userId(), name);
    }

    private String activityId(Client c, String name) {
        return jdbc.queryForObject("SELECT source_activity_id FROM runs WHERE user_id = ? AND name = ?",
                String.class, c.userId(), name);
    }

    private static final java.util.concurrent.atomic.AtomicLong EVENT_TIME = new java.util.concurrent.atomic.AtomicLong(1759800000);

    private void deliver(String objectType, String aspect, String objectId, String ownerId, String updates) {
        String body = "{\"object_type\":\"" + objectType + "\",\"aspect_type\":\"" + aspect + "\",\"object_id\":"
                + objectId + ",\"owner_id\":" + ownerId + ",\"subscription_id\":1,\"event_time\":"
                + EVENT_TIME.incrementAndGet()
                + (updates == null ? "" : ",\"updates\":" + updates) + "}";
        HttpReply r = post("/api/fitness/strava/webhook", null, null, body);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        webhooks.processPending();
    }

    // ── connect + import ─────────────────────────────────────────────────────

    @Test
    @DisplayName("connect → callback → initial import: six runs stored, the ride and the 400-day-old run skipped")
    void connectImports() throws Exception {
        Client a = client();
        assertThat(connect(a)).isEqualTo("connected");

        assertThat(storedRuns(a)).isEqualTo(6);
        JsonNode page = list(a);
        assertThat(page.get("total").asInt()).isEqualTo(6);
        assertThat(names(page)).first().isEqualTo("Morning Run");
        assertThat(names(page)).doesNotContain("Evening Ride", "Old Winter Run");

        JsonNode conn = json(httpGet("/api/fitness/connections", a.token())).get(0);
        assertThat(conn.get("connected").asBoolean()).isTrue();
        assertThat(conn.get("lastSyncStatus").asText()).isEqualTo("OK");
        assertThat(conn.get("mock").asBoolean()).isTrue();
        assertThat(conn.toString()).doesNotContain("mock-access-").doesNotContain("mock-refresh-");

        // Tokens are stored encrypted, never as issued.
        String stored = jdbc.queryForObject("SELECT access_token_encrypted FROM fitness_connections WHERE user_id = ?",
                String.class, a.userId());
        assertThat(stored).doesNotStartWith("mock-access-");
    }

    @Test
    @DisplayName("run detail comes from FitLink's copy: distance, time, pace, HR, elevation, route")
    void detail() throws Exception {
        Client a = client();
        connect(a);
        JsonNode d = json(httpGet("/api/fitness/runs/" + runId(a, "Morning Run"), a.token()));
        assertThat(d.get("distanceMeters").asDouble()).isEqualTo(5240.0);
        assertThat(d.get("movingTimeSeconds").asInt()).isEqualTo(1721);
        assertThat(d.get("paceSecondsPerKm").asDouble()).isBetween(328.0, 329.0);
        assertThat(d.get("averageHeartrate").asDouble()).isEqualTo(158.0);
        assertThat(d.get("maxHeartrate").asDouble()).isEqualTo(174.0);
        assertThat(d.get("totalElevationGainMeters").asDouble()).isEqualTo(42.0);
        assertThat(d.get("routePolyline").asText()).isNotBlank();
        assertThat(d.get("source").asText()).isEqualTo("STRAVA");
    }

    @Test
    @DisplayName("totals and weekly/monthly series are computed from stored runs")
    void stats() throws Exception {
        Client a = client();
        connect(a);
        JsonNode all = json(httpGet("/api/fitness/runs/stats?range=all", a.token()));
        assertThat(all.get("runs").asInt()).isEqualTo(6);
        double total = 5240 + 8100 + 6000 + 10400 + 4020 + 15300;
        assertThat(all.get("distanceMeters").asDouble()).isEqualTo(total);
        assertThat(all.get("longestRunMeters").asDouble()).isEqualTo(15300.0);
        long moving = 1721 + 2490 + 1860 + 3905 + 1560 + 5520;
        assertThat(all.get("movingTimeSeconds").asLong()).isEqualTo(moving);
        assertThat(all.get("averagePaceSecondsPerKm").asDouble()).isCloseTo(moving / (total / 1000),
                org.assertj.core.data.Offset.offset(0.01));

        JsonNode weekly = json(httpGet("/api/fitness/runs/weekly", a.token()));
        assertThat(weekly.size()).isEqualTo(8);
        double weeklySum = 0;
        for (JsonNode w : weekly) weeklySum += w.get("distanceMeters").asDouble();
        assertThat(weeklySum).as("all six runs are inside 8 weeks").isEqualTo(total);
        assertThat(json(httpGet("/api/fitness/runs/monthly", a.token())).size()).isEqualTo(12);
        assertThat(httpGet("/api/fitness/runs/stats?range=year", a.token()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("sync is idempotent: a second pass and an edited activity update rows, never add them")
    void syncIdempotent() throws Exception {
        Client a = client();
        connect(a);
        assertThat(post("/api/fitness/strava/sync", a.token(), null, "{}").status()).isEqualTo(200);
        assertThat(storedRuns(a)).isEqualTo(6);

        mock.updateRun(a.athlete(), activityId(a, "Morning Run"));
        // An incremental pass reads from two days before the last one — the
        // edited run (yesterday) is inside it.
        HttpReply sync = post("/api/fitness/strava/sync", a.token(), null, "{}");
        assertThat(sync.status()).as(sync.body()).isEqualTo(200);
        assertThat(storedRuns(a)).isEqualTo(6);
        assertThat(names(list(a))).contains("Morning Run (edited)").doesNotContain("Morning Run");
    }

    // ── isolation ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("two clients: each sees only their own runs; another's run id is 404; userId cannot be borrowed")
    void isolation() throws Exception {
        Client a = client(), b = client();
        connect(a);
        connect(b);
        mock.addRun(b.athlete());
        assertThat(post("/api/fitness/strava/sync", b.token(), null, "{}").status()).isEqualTo(200);
        assertThat(storedRuns(a)).isEqualTo(6);
        assertThat(storedRuns(b)).isEqualTo(7);

        Long bRun = runId(b, "Evening Run");
        assertThat(httpGet("/api/fitness/runs/" + bRun, a.token()).status()).isEqualTo(404);
        assertThat(httpGet("/api/fitness/runs/" + bRun, b.token()).status()).isEqualTo(200);
        assertThat(names(list(a))).doesNotContain("Evening Run");
        assertThat(json(httpGet("/api/fitness/runs/stats", a.token())).get("runs").asInt()).isEqualTo(6);

        // Naming B explicitly does not make B's runs A's.
        int status = httpGet("/api/fitness/runs?userId=" + b.userId(), a.token()).status();
        assertThat(status).isIn(403, 404);
        // Not a client's feature for anyone else, and not for strangers.
        String coach = fixtures.tokenForCoach(fixtures.coach());
        assertThat(httpGet("/api/fitness/runs", coach).status()).isEqualTo(403);
        assertThat(httpGet("/api/fitness/runs", null).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("one Strava athlete, one FitLink account: a second account is refused at the callback")
    void athleteLinkedOnce() throws Exception {
        Client a = client(), b = client();
        // B already holds A's athlete id.
        jdbc.update("""
                INSERT INTO fitness_connections (user_id, provider, provider_user_id, access_token_encrypted,
                    refresh_token_encrypted, token_expires_at) VALUES (?, 'STRAVA', ?, 'x', 'x', now())""",
                b.userId(), a.athlete());
        assertThat(connect(a)).isEqualTo("taken");
        assertThat(storedRuns(a)).isZero();
    }

    // ── disconnect / reconnect ───────────────────────────────────────────────

    @Test
    @DisplayName("disconnect: tokens gone, access withdrawn at Strava, every run and its detail still there")
    void disconnectKeepsRuns() throws Exception {
        Client a = client();
        connect(a);
        Long id = runId(a, "Long Run");

        assertThat(delete("/api/fitness/strava", a.token()).status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_connections WHERE user_id = ?",
                Integer.class, a.userId())).isZero();

        assertThat(list(a).get("total").asInt()).isEqualTo(6);
        JsonNode d = json(httpGet("/api/fitness/runs/" + id, a.token()));
        assertThat(d.get("distanceMeters").asDouble()).isEqualTo(15300.0);
        assertThat(json(httpGet("/api/fitness/runs/stats", a.token())).get("runs").asInt()).isEqualTo(6);

        // Nothing left to sync with — said, not faked.
        assertThat(post("/api/fitness/strava/sync", a.token(), null, "{}").status()).isEqualTo(409);
        JsonNode conn = json(httpGet("/api/fitness/connections", a.token())).get(0);
        assertThat(conn.get("connected").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("reconnect after disconnect: existing runs not duplicated, new ones imported")
    void reconnect() throws Exception {
        Client a = client();
        connect(a);
        delete("/api/fitness/strava", a.token());
        mock.addRun(a.athlete());

        assertThat(connect(a)).isEqualTo("connected");
        assertThat(storedRuns(a)).isEqualTo(7);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM (SELECT source_activity_id FROM runs WHERE user_id = ?
                GROUP BY source_activity_id HAVING count(*) > 1) d""", Integer.class, a.userId())).isZero();
        assertThat(names(list(a))).first().isEqualTo("Evening Run");
    }

    // ── tokens ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("an expired access token is refreshed before the sync, transparently")
    void refresh() throws Exception {
        Client a = client();
        connect(a);
        String before = jdbc.queryForObject("SELECT access_token_encrypted FROM fitness_connections WHERE user_id = ?",
                String.class, a.userId());
        mock.expireAccessTokens(a.athlete());
        jdbc.update("UPDATE fitness_connections SET token_expires_at = now() - interval '1 hour' WHERE user_id = ?",
                a.userId());

        assertThat(post("/api/fitness/strava/sync", a.token(), null, "{}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT access_token_encrypted FROM fitness_connections WHERE user_id = ?",
                String.class, a.userId())).isNotEqualTo(before);
    }

    @Test
    @DisplayName("access revoked at Strava: sync says reconnect, the connection shows expired, runs stay")
    void revokedOnStrava() throws Exception {
        Client a = client();
        connect(a);
        mock.revokeAthlete(a.athlete());

        HttpReply sync = post("/api/fitness/strava/sync", a.token(), null, "{}");
        assertThat(sync.status()).isEqualTo(409);
        assertThat(sync.body()).contains("reconnect");
        JsonNode conn = json(httpGet("/api/fitness/connections", a.token())).get(0);
        assertThat(conn.get("needsReauth").asBoolean()).isTrue();
        assertThat(conn.get("lastSyncStatus").asText()).isEqualTo("FAILED");
        assertThat(list(a).get("total").asInt()).isEqualTo(6);
    }

    // ── webhooks ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("webhook handshake: the challenge is echoed only for the right verify token")
    void webhookHandshake() {
        HttpReply ok = httpGet("/api/fitness/strava/webhook?hub.mode=subscribe&hub.verify_token=it-verify-token"
                + "&hub.challenge=abc123", null);
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.body()).isEqualTo("{\"hub.challenge\":\"abc123\"}");
        assertThat(httpGet("/api/fitness/strava/webhook?hub.mode=subscribe&hub.verify_token=wrong"
                + "&hub.challenge=abc123", null).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("webhook CREATE / UPDATE / DELETE: imported, updated in place, hidden-but-kept")
    void webhookEvents() throws Exception {
        Client a = client();
        connect(a);

        String newId = mock.addRun(a.athlete()).providerActivityId();
        deliver("activity", "create", newId, a.athlete(), null);
        assertThat(storedRuns(a)).isEqualTo(7);
        // The single read carries calories, which the list does not.
        assertThat(jdbc.queryForObject("SELECT calories FROM runs WHERE source_activity_id = ?",
                Double.class, newId)).isEqualTo(431.0);

        mock.updateRun(a.athlete(), newId);
        deliver("activity", "update", newId, a.athlete(), "{\"title\":\"x\"}");
        assertThat(storedRuns(a)).isEqualTo(7);
        assertThat(names(list(a))).contains("Evening Run (edited)");

        Long rowId = runId(a, "Evening Run (edited)");
        mock.deleteRun(a.athlete(), newId);
        deliver("activity", "delete", newId, a.athlete(), null);
        assertThat(list(a).get("total").asInt()).isEqualTo(6);
        assertThat(httpGet("/api/fitness/runs/" + rowId, a.token()).status()).isEqualTo(404);
        assertThat(storedRuns(a)).as("kept, marked source-deleted").isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT source_deleted_at IS NOT NULL FROM runs WHERE id = ?",
                Boolean.class, rowId)).isTrue();

        // A sync after the delete does not bring it back (Strava no longer lists it).
        post("/api/fitness/strava/sync", a.token(), null, "{}");
        assertThat(list(a).get("total").asInt()).isEqualTo(6);
    }

    @Test
    @DisplayName("forged webhooks change nothing: a delete for a run Strava still has, an unknown athlete")
    void forgedWebhooks() throws Exception {
        Client a = client();
        connect(a);
        String existing = activityId(a, "Morning Run");
        deliver("activity", "delete", existing, a.athlete(), null);
        assertThat(list(a).get("total").asInt()).isEqualTo(6);

        // An athlete not connected here: not even stored.
        deliver("activity", "create", "123", "42", null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_webhook_events WHERE owner_id = '42'",
                Integer.class)).isZero();

        // Strava's retry of the same event is stored once.
        String same = "{\"object_type\":\"activity\",\"aspect_type\":\"update\",\"object_id\":" + existing
                + ",\"owner_id\":" + a.athlete() + ",\"event_time\":1700000000}";
        post("/api/fitness/strava/webhook", null, null, same);
        post("/api/fitness/strava/webhook", null, null, same);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_webhook_events WHERE object_id = ? AND aspect_type = 'update'",
                Integer.class, existing)).isEqualTo(1);

        HttpReply malformed = post("/api/fitness/strava/webhook", null, null,
                "{\"object_type\":\"activity\",\"aspect_type\":\"drop table\",\"object_id\":1,\"owner_id\":2}");
        assertThat(malformed.status()).isEqualTo(400);
    }

    @Test
    @DisplayName("athlete deauthorization event: connection removed once Strava confirms; runs stay")
    void deauthorizationEvent() throws Exception {
        Client a = client();
        connect(a);
        // Without the revoke actually happening at Strava, the event is not believed.
        deliver("athlete", "update", a.athlete(), a.athlete(), "{\"authorized\":\"false\"}");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_connections WHERE user_id = ?",
                Integer.class, a.userId())).isEqualTo(1);

        mock.revokeAthlete(a.athlete());
        deliver("athlete", "update", a.athlete(), a.athlete(), "{\"authorized\":\"false\"}");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_connections WHERE user_id = ?",
                Integer.class, a.userId())).isZero();
        assertThat(list(a).get("total").asInt()).isEqualTo(6);
    }

    @Test
    @DisplayName("the mock simulation endpoints drive the same webhook path")
    void mockEndpoints() throws Exception {
        Client a = client();
        connect(a);
        HttpReply created = post("/api/fitness/strava/mock/activities", a.token(), null, "{}");
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        assertThat(storedRuns(a)).isEqualTo(7);
        String id = activityId(a, "Evening Run");
        assertThat(patch("/api/fitness/strava/mock/activities/" + id, a.token(), null).status()).isEqualTo(200);
        assertThat(names(list(a))).contains("Evening Run (edited)");
        assertThat(delete("/api/fitness/strava/mock/activities/" + id, a.token()).status()).isEqualTo(200);
        assertThat(list(a).get("total").asInt()).isEqualTo(6);
    }

    @Test
    @DisplayName("someone else's consent link cannot link a Strava account to its sender (review F1)")
    void consentLinkIsBoundToItsStarter() throws Exception {
        Client attacker = client(), victim = client();
        // The attacker starts a connect and sends the consent link to the victim,
        // who approves it while signed in to their own FitLink account.
        String link = consentUrl(attacker);
        assertThat(complete(victim, link)).isEqualTo("failed");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_connections", Integer.class)).isZero();
        assertThat(storedRuns(attacker)).isZero();
        assertThat(storedRuns(victim)).isZero();
        // The link is spent: the attacker cannot complete it afterwards either.
        assertThat(complete(attacker, link)).isEqualTo("failed");
    }

    @Test
    @DisplayName("a deauthorization event for a connection already awaiting reconnect removes nothing (review F2)")
    void deauthorizationNeedsProof() throws Exception {
        Client a = client();
        connect(a);
        jdbc.update("UPDATE fitness_connections SET needs_reauth = true WHERE user_id = ?", a.userId());
        mock.revokeAthlete(a.athlete());
        deliver("athlete", "update", a.athlete(), a.athlete(), "{\"authorized\":\"false\"}");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fitness_connections WHERE user_id = ?",
                Integer.class, a.userId())).isEqualTo(1);
    }

    @Test
    @DisplayName("the public callback only hands code and state back to the app")
    void callbackDeclinedAndMalformed() throws Exception {
        HttpResponse<String> r = NO_REDIRECTS.send(HttpRequest.newBuilder(URI.create(
                "http://localhost:" + port + "/api/fitness/strava/callback?error=access_denied")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.headers().firstValue("Location").orElseThrow()).endsWith("status=declined");
        r = NO_REDIRECTS.send(HttpRequest.newBuilder(URI.create(
                "http://localhost:" + port + "/api/fitness/strava/callback?code=x")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.headers().firstValue("Location").orElseThrow()).endsWith("status=failed");
    }

    @Test
    @DisplayName("a refused token refresh is recorded as needs-reconnect (it used to be rolled back)")
    void refusedRefreshIsRecorded() throws Exception {
        Client a = client();
        connect(a);
        mock.revokeAthlete(a.athlete());
        jdbc.update("UPDATE fitness_connections SET token_expires_at = now() - interval '1 hour' WHERE user_id = ?",
                a.userId());
        assertThat(post("/api/fitness/strava/sync", a.token(), null, "{}").status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT needs_reauth FROM fitness_connections WHERE user_id = ?",
                Boolean.class, a.userId())).isTrue();
    }
}
