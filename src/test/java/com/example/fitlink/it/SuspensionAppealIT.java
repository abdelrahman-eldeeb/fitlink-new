package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decision 2026-09-20: a suspended client, coach or gym can appeal the
 * reason they were suspended, and an admin decides whether to reinstate.
 *
 * <p>So a suspended client now signs in too — to an appeal-only session: who
 * am I, why am I suspended, my appeals, sign out. A coach or gym keeps its
 * scanner-only session and gains the same appeal calls. A suspended admin is
 * still refused at the door. One open appeal at a time; after a rejection the
 * account may appeal again. Reinstating goes through the existing reinstatement
 * path, so the account comes back exactly as it does when an admin enables it
 * from the user list.
 *
 * <p>Suspended through the admin endpoint, not SQL: the reason and the date it
 * was recorded are part of what is under test.
 */
class SuspensionAppealIT extends IntegrationTestBase {

    private static final String MINE = "/api/auth/suspension-appeals";
    private static final String QUEUE = "/api/admin/appeals";
    private static final String STATUS = "/api/auth/account-status";
    private static final String PASSWORD = "Appeal-IT-1";

    @Autowired private PasswordEncoder passwordEncoder;

    // ── helpers ──────────────────────────────────────────────────────────

    private Long clientUser(Long client) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
    }

    private Long coachUser(Long coach) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
    }

    private Long gymManager(Long gym) {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
    }

    private void suspend(String admin, Long userId, String reason) {
        HttpReply r = patch("/api/admin/users/" + userId + "/suspend", admin,
                "{\"reason\":\"" + reason + "\",\"durationDays\":30}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private HttpReply get(String path, String token) {
        try {
            var builder = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path)).GET();
            if (token != null) builder.header("Authorization", "Bearer " + token);
            var r = java.net.http.HttpClient.newHttpClient().send(builder.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A real password sign-in: the door is part of what is under test. */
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

    private static long id(String json) {
        var m = java.util.regex.Pattern.compile("\"id\":(\\d+)").matcher(json);
        assertThat(m.find()).as("id in %s", json).isTrue();
        return Long.parseLong(m.group(1));
    }

    private HttpReply appeal(String token, String text) {
        return post(MINE, token, null, "{\"text\":\"" + text + "\"}");
    }

    private String userStatus(Long userId) {
        return jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userId);
    }

    private String appealStatus(long appealId) {
        return jdbc.queryForObject("SELECT status FROM appeals WHERE id = ?", String.class, appealId);
    }

    private int notifications(Long userId, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND message_key = ?",
                Integer.class, userId, key);
    }

    // ── the suspended client's door ──────────────────────────────────────

    @Test
    @DisplayName("a suspended client signs in to an appeal-only session: reason, appeals, sign-out — nothing else")
    void suspendedClientSignsInToAppealsOnly() {
        Long client = fixtures.client();
        Long user = clientUser(client);
        suspend(fixtures.adminToken(), user, "Abusive messages to a coach");

        HttpReply signedIn = signIn(user);
        assertThat(signedIn.status()).as(signedIn.body()).isEqualTo(200);
        String token = field(signedIn.body(), "token");

        HttpReply me = get("/api/auth/me", token);
        assertThat(me.status()).as(me.body()).isEqualTo(200);
        assertThat(me.body()).contains("\"status\":\"SUSPENDED\"");
        HttpReply status = get(STATUS, token);
        assertThat(status.status()).as(status.body()).isEqualTo(200);
        assertThat(status.body()).contains("\"suspended\":true")
                .contains("\"reason\":\"Abusive messages to a coach\"")
                .contains("\"suspendedAt\":\"").contains("\"suspendedUntil\":\"")
                .contains("\"scannerEnabled\":false");
        HttpReply mine = get(MINE, token);
        assertThat(mine.status()).as(mine.body()).isEqualTo(200);
        assertThat(mine.body()).isEqualTo("[]");
        assertThat(get("/api/auth/sessions", token).status()).isEqualTo(200);

        for (String path : new String[] {"/api/users/" + user + "/client-profile",
                "/api/bookings/client/" + client, "/api/notifications", "/api/coaches/search",
                "/api/users/" + user + "/penalty-charges"}) {
            assertThat(get(path, token).status()).as("GET " + path).isEqualTo(403);
        }
        // The scanner is a coach's and gym's, never a client's.
        assertThat(post("/api/qr/verify", token, null, "{\"token\":\"x\"}").status()).isEqualTo(403);
        assertThat(patch("/api/users/" + user, token, "{\"fullName\":\"Renamed\"}").status()).isEqualTo(403);

        assertThat(post("/api/auth/logout", token, null, "{}").status()).isEqualTo(204);
        assertThat(get("/api/auth/me", token).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("a suspended admin is still refused: the session reaches nothing, appeals included")
    void suspendedAdminStaysLockedOut() {
        String admin = fixtures.adminToken();
        Long adminUser = jdbc.queryForObject("SELECT id FROM users WHERE role = 'ADMIN' ORDER BY id DESC LIMIT 1",
                Long.class);
        jdbc.update("UPDATE users SET status = 'SUSPENDED', suspension_reason = 'IT' WHERE id = ?", adminUser);

        assertThat(get("/api/auth/me", admin).status()).isEqualTo(401);
        HttpReply signedIn = signIn(adminUser);
        if (signedIn.status() == 200) {
            String token = field(signedIn.body(), "token");
            assertThat(get("/api/auth/me", token).status()).isEqualTo(401);
            assertThat(get(MINE, token).status()).isEqualTo(401);
            assertThat(appeal(token, "Let me back in").status()).isEqualTo(401);
        }
    }

    // ── appealing ────────────────────────────────────────────────────────

    @Test
    @DisplayName("a suspended client, coach and gym each submit an appeal and see it, with what it was against")
    void everyRoleAppealsAndSeesIt() {
        String admin = fixtures.adminToken();
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        suspend(admin, clientUser(client), "Client reason");
        suspend(admin, coachUser(coach), "Coach reason");
        suspend(admin, gymManager(gym), "Gym reason");

        String[][] cases = {
                {fixtures.tokenForClient(client), "Client reason"},
                {fixtures.tokenForCoach(coach), "Coach reason"},
                {fixtures.tokenForGymManager(gym), "Gym reason"}};
        for (String[] c : cases) {
            HttpReply submitted = appeal(c[0], "It was a misunderstanding");
            assertThat(submitted.status()).as(submitted.body()).isEqualTo(201);
            assertThat(submitted.body()).contains("\"status\":\"PENDING\"")
                    .contains("\"text\":\"It was a misunderstanding\"")
                    .contains("\"suspensionReason\":\"" + c[1] + "\"");
            HttpReply mine = get(MINE, c[0]);
            assertThat(mine.status()).as(mine.body()).isEqualTo(200);
            assertThat(mine.body()).contains("\"id\":" + id(submitted.body())).contains("\"status\":\"PENDING\"");
        }

        HttpReply queue = get(QUEUE, admin);
        assertThat(queue.status()).as(queue.body()).isEqualTo(200);
        assertThat(queue.body()).contains("\"role\":\"CLIENT\"").contains("\"role\":\"COACH\"")
                .contains("\"role\":\"GYM_MANAGER\"").contains("\"suspensionReason\":\"Gym reason\"");
    }

    @Test
    @DisplayName("one open appeal at a time; the text is required and capped; an active account has nothing to appeal")
    void oneOpenAppealAtATime() {
        Long client = fixtures.client();
        suspend(fixtures.adminToken(), clientUser(client), "Reason");
        String token = fixtures.tokenForClient(client);

        assertThat(appeal(token, "First").status()).isEqualTo(201);
        HttpReply second = appeal(token, "Second");
        assertThat(second.status()).as(second.body()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appeals", Integer.class)).isEqualTo(1);

        Long other = fixtures.client();
        suspend(fixtures.adminToken(), clientUser(other), "Reason");
        String otherToken = fixtures.tokenForClient(other);
        assertThat(appeal(otherToken, "   ").status()).isEqualTo(400);
        assertThat(appeal(otherToken, "x".repeat(1001)).status()).isEqualTo(400);
        assertThat(appeal(otherToken, "x".repeat(1000)).status()).isEqualTo(201);

        Long active = fixtures.client();
        assertThat(appeal(fixtures.tokenForClient(active), "Why not").status()).isEqualTo(409);
    }

    // ── the admin's decision ─────────────────────────────────────────────

    @Test
    @DisplayName("admin reinstates: the account is active on the same session, the appeal accepted, the user told")
    void adminReinstates() {
        String admin = fixtures.adminToken();
        Long client = fixtures.client();
        Long user = clientUser(client);
        suspend(admin, user, "Reason");
        String token = fixtures.tokenForClient(client);
        long appealId = id(appeal(token, "Please").body());

        HttpReply decided = patch(QUEUE + "/" + appealId + "/respond", admin,
                "{\"decision\":\"APPROVED\",\"adminNotes\":\"Fair enough\"}");
        assertThat(decided.status()).as(decided.body()).isEqualTo(200);

        assertThat(userStatus(user)).isEqualTo("ACTIVE");
        assertThat(appealStatus(appealId)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("SELECT suspension_reason FROM users WHERE id = ?", String.class, user))
                .isNull();
        assertThat(notifications(user, "account.appealApproved")).isEqualTo(1);
        assertThat(get("/api/users/" + user + "/client-profile", token).status()).isEqualTo(200);
        assertThat(get(QUEUE, admin).body()).isEqualTo("[]");
        // One-shot: a decided appeal cannot be decided again.
        assertThat(patch(QUEUE + "/" + appealId + "/respond", admin,
                "{\"decision\":\"REJECTED\",\"adminNotes\":\"No\"}").status()).isEqualTo(409);
    }

    @Test
    @DisplayName("admin rejects with a reply: still suspended, the reply visible, and the account may appeal again")
    void adminRejects() {
        String admin = fixtures.adminToken();
        Long coach = fixtures.coach();
        Long user = coachUser(coach);
        suspend(admin, user, "Reason");
        String token = fixtures.tokenForCoach(coach);
        long appealId = id(appeal(token, "Please").body());

        // A rejection says why.
        assertThat(patch(QUEUE + "/" + appealId + "/respond", admin,
                "{\"decision\":\"REJECTED\",\"adminNotes\":\"  \"}").status()).isEqualTo(400);
        assertThat(patch(QUEUE + "/" + appealId + "/respond", admin,
                "{\"decision\":\"MAYBE\",\"adminNotes\":\"x\"}").status()).isEqualTo(400);

        HttpReply decided = patch(QUEUE + "/" + appealId + "/respond", admin,
                "{\"decision\":\"REJECTED\",\"adminNotes\":\"The reports were verified\"}");
        assertThat(decided.status()).as(decided.body()).isEqualTo(200);

        assertThat(userStatus(user)).isEqualTo("SUSPENDED");
        assertThat(appealStatus(appealId)).isEqualTo("REJECTED");
        assertThat(notifications(user, "account.appealRejected")).isEqualTo(1);
        HttpReply mine = get(MINE, token);
        assertThat(mine.body()).contains("\"status\":\"REJECTED\"")
                .contains("\"adminNotes\":\"The reports were verified\"");

        // One appeal per suspension (owner decision 2026-09-20): rejected is the
        // end of it.
        HttpReply again = appeal(token, "New evidence");
        assertThat(again.status()).as(again.body()).isEqualTo(409);
        assertThat(again.body()).contains("already appealed");
    }

    @Test
    @DisplayName("one appeal per suspension: a later suspension may be appealed again, and the queue shows the earlier one")
    void aLaterSuspensionMayBeAppealed() {
        String admin = fixtures.adminToken();
        Long coach = fixtures.coach();
        Long user = coachUser(coach);
        suspend(admin, user, "First reason");
        String token = fixtures.tokenForCoach(coach);
        long first = id(appeal(token, "Please, the first time").body());
        assertThat(patch(QUEUE + "/" + first + "/respond", admin,
                "{\"decision\":\"REJECTED\",\"adminNotes\":\"The reports were verified\"}").status()).isEqualTo(200);

        // Serve it out, then be suspended again: a new suspension, a new appeal.
        assertThat(patch("/api/admin/users/" + user + "/status", admin,
                "{\"status\":\"ACTIVE\"}").status()).isEqualTo(200);
        suspend(admin, user, "Second reason");
        String after = fixtures.tokenForCoach(coach);

        HttpReply second = appeal(after, "This one is different");
        assertThat(second.status()).as(second.body()).isEqualTo(201);
        assertThat(second.body()).contains("Second reason");

        HttpReply queue = get(QUEUE, admin);
        assertThat(queue.body()).contains("\"text\":\"This one is different\"").contains("\"history\":[{")
                .contains("The reports were verified");
    }

    @Test
    @DisplayName("only an admin reviews: a client, a coach and a suspended account are refused the queue and the decision")
    void nonAdminCannotReview() {
        String admin = fixtures.adminToken();
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        suspend(admin, clientUser(client), "Reason");
        String suspended = fixtures.tokenForClient(client);
        long appealId = id(appeal(suspended, "Please").body());
        String activeClient = fixtures.tokenForClient(fixtures.client());
        String activeCoach = fixtures.tokenForCoach(coach);

        for (String token : new String[] {suspended, activeClient, activeCoach}) {
            assertThat(get(QUEUE, token).status()).isEqualTo(403);
            assertThat(patch(QUEUE + "/" + appealId + "/respond", token,
                    "{\"decision\":\"APPROVED\",\"adminNotes\":null}").status()).isEqualTo(403);
        }
        assertThat(userStatus(clientUser(client))).isEqualTo("SUSPENDED");
        assertThat(appealStatus(appealId)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("reinstated another way, an open appeal is closed and leaves the queue")
    void reinstatedElsewhereClosesTheAppeal() {
        String admin = fixtures.adminToken();
        Long client = fixtures.client();
        Long user = clientUser(client);
        suspend(admin, user, "Reason");
        long appealId = id(appeal(fixtures.tokenForClient(client), "Please").body());

        assertThat(patch("/api/admin/users/" + user + "/status", admin, "{\"status\":\"ACTIVE\"}").status())
                .isEqualTo(200);

        assertThat(appealStatus(appealId)).isEqualTo("CLOSED");
        assertThat(get(QUEUE, admin).body()).isEqualTo("[]");
        // Suspended again later, the account may appeal afresh.
        suspend(admin, user, "Second reason");
        assertThat(appeal(fixtures.tokenForClient(client), "Again").status()).isEqualTo(201);
    }

    // ── the reason is always recorded ────────────────────────────────────

    @Test
    @DisplayName("an admin suspension needs a reason, and the status toggle no longer suspends without one")
    void suspensionNeedsAReason() {
        String admin = fixtures.adminToken();
        Long user = clientUser(fixtures.client());

        assertThat(patch("/api/admin/users/" + user + "/suspend", admin,
                "{\"reason\":\"  \",\"durationDays\":7}").status()).isEqualTo(400);
        assertThat(patch("/api/admin/users/" + user + "/suspend", admin,
                "{\"durationDays\":7}").status()).isEqualTo(400);
        assertThat(patch("/api/admin/users/" + user + "/status", admin,
                "{\"status\":\"SUSPENDED\"}").status()).isEqualTo(400);
        assertThat(userStatus(user)).isEqualTo("ACTIVE");
    }
}
