package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-19: a suspended coach or gym disappears from search and
 * discovery — every list a client (or a stranger) can reach — and opening one
 * by a link answers 404, the same as for an account FitLink never approved.
 * Admin still sees them; so does a gym looking at its own roster.
 *
 * <p>Suspended is {@code users.status = SUSPENDED}: a coach through their
 * user, a gym through its manager's (SuspensionGate).
 */
class SuspendedHiddenFromDiscoveryIT extends IntegrationTestBase {

    private Long liveCoach, suspendedCoach, pendingCoach;
    private Long liveGym, suspendedGym, pendingGym;
    private Long client;
    private String clientToken;

    private void suspend(String userIdSql, Long id) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = (" + userIdSql + ")", id);
    }

    private HttpReply get(String path, String token) {
        try {
            var b = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path)).GET();
            if (token != null) b.header("Authorization", "Bearer " + token);
            var r = java.net.http.HttpClient.newHttpClient().send(b.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String id(Long id) {
        return "\"id\":" + id + ",";
    }

    @BeforeEach
    void accounts() {
        liveCoach = fixtures.coach();
        suspendedCoach = fixtures.coach();
        pendingCoach = fixtures.coach();
        liveGym = fixtures.gym();
        suspendedGym = fixtures.gym();
        pendingGym = fixtures.pendingGym();
        client = fixtures.client();
        clientToken = fixtures.tokenForClient(client);
        jdbc.update("UPDATE coach_profiles SET approval_status = 'PENDING' WHERE id = ?", pendingCoach);
    }

    private void suspendCoach(Long coach) {
        suspend("SELECT user_id FROM coach_profiles WHERE id = ?", coach);
    }

    private void suspendGym(Long gym) {
        suspend("SELECT manager_user_id FROM gyms WHERE id = ?", gym);
    }

    @Test
    @DisplayName("coach search and recommendations list only approved, unsuspended coaches")
    void coachSearchHidesSuspendedAndPending() {
        suspendCoach(suspendedCoach);

        for (String path : new String[] {"/api/coaches/search",
                "/api/coaches/recommended?clientProfileId=" + client}) {
            var reply = get(path, clientToken);
            assertThat(reply.status()).as(path + " " + reply.body()).isEqualTo(200);
            assertThat(reply.body()).as(path).contains(id(liveCoach))
                    .doesNotContain(id(suspendedCoach)).doesNotContain(id(pendingCoach));
        }
    }

    @Test
    @DisplayName("a suspended or unapproved coach opened by link is not found for a client; admin still sees them")
    void coachDetailHiddenFromClients() {
        suspendCoach(suspendedCoach);

        assertThat(get("/api/coaches/" + liveCoach, clientToken).status()).isEqualTo(200);
        assertThat(get("/api/coaches/" + suspendedCoach, clientToken).status()).isEqualTo(404);
        assertThat(get("/api/coaches/" + pendingCoach, clientToken).status()).isEqualTo(404);

        String admin = fixtures.adminToken();
        assertThat(get("/api/coaches/" + suspendedCoach, admin).status()).isEqualTo(200);
        assertThat(get("/api/coaches/" + pendingCoach, admin).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("gym search, the public directory and the class feed leave out suspended and pending gyms")
    void gymListsHideSuspendedAndPending() {
        Long liveClass = fixtures.classSchedule(liveGym, 5);
        Long suspendedClass = fixtures.classSchedule(suspendedGym, 5);
        suspendGym(suspendedGym);

        var search = get("/api/gyms/search", clientToken);
        assertThat(search.status()).isEqualTo(200);
        assertThat(search.body()).contains(id(liveGym))
                .doesNotContain(id(suspendedGym)).doesNotContain(id(pendingGym));

        // Public: coach sign-up reads it before any account exists.
        var directory = get("/api/gyms/directory", null);
        assertThat(directory.status()).isEqualTo(200);
        assertThat(directory.body()).contains(id(liveGym))
                .doesNotContain(id(suspendedGym)).doesNotContain(id(pendingGym));

        var feed = get("/api/classes?limit=50", clientToken);
        assertThat(feed.status()).isEqualTo(200);
        assertThat(feed.body()).contains(id(liveClass)).doesNotContain(id(suspendedClass));
    }

    @Test
    @DisplayName("a suspended gym by link — detail, classes, tiers, packages — is not found for a client; admin sees it")
    void gymPagesHiddenFromClients() {
        Long suspendedClass = fixtures.classSchedule(suspendedGym, 5);
        fixtures.membershipTier(suspendedGym, new BigDecimal("400.00"));
        suspendGym(suspendedGym);

        assertThat(get("/api/gyms/" + liveGym, clientToken).status()).isEqualTo(200);
        assertThat(get("/api/gyms/" + liveGym + "/classes", clientToken).status()).isEqualTo(200);
        for (String path : new String[] {
                "/api/gyms/" + suspendedGym,
                "/api/gyms/" + suspendedGym + "/classes",
                "/api/classes/" + suspendedClass,
                "/api/gyms/" + suspendedGym + "/membership-tiers",
                "/api/gyms/" + suspendedGym + "/coach-packages",
                "/api/gyms/" + suspendedGym + "/coaches",
                "/api/gyms/" + pendingGym}) {
            assertThat(get(path, clientToken).status()).as(path).isEqualTo(404);
        }

        String admin = fixtures.adminToken();
        assertThat(get("/api/gyms/" + suspendedGym, admin).status()).isEqualTo(200);
        assertThat(get("/api/gyms/" + suspendedGym + "/classes", admin).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("a gym's page shows clients only its live coaches and their packages; the gym still sees its whole roster")
    void suspendedCoachLeavesTheGymPage() {
        fixtures.affiliate(liveCoach, liveGym);
        fixtures.affiliate(suspendedCoach, liveGym);
        fixtures.affiliate(pendingCoach, liveGym);
        Long livePackage = fixtures.coachPackage(liveCoach, new BigDecimal("900.00"));
        Long suspendedPackage = fixtures.coachPackage(suspendedCoach, new BigDecimal("900.00"));
        suspendCoach(suspendedCoach);

        var roster = get("/api/gyms/" + liveGym + "/coaches", clientToken);
        assertThat(roster.status()).isEqualTo(200);
        assertThat(roster.body()).contains(id(liveCoach))
                .doesNotContain(id(suspendedCoach)).doesNotContain(id(pendingCoach));

        var packages = get("/api/gyms/" + liveGym + "/coach-packages", clientToken);
        assertThat(packages.status()).isEqualTo(200);
        assertThat(packages.body()).contains(id(livePackage)).doesNotContain(id(suspendedPackage));

        var own = get("/api/gyms/" + liveGym + "/coaches", fixtures.tokenForGymManager(liveGym));
        assertThat(own.body()).contains(id(liveCoach)).contains(id(suspendedCoach));
    }

    @Test
    @DisplayName("open coaching positions leave out a suspended gym's")
    void positionsOfSuspendedGymHidden() {
        for (Long gym : new Long[] {liveGym, suspendedGym}) {
            var made = post("/api/gyms/" + gym + "/positions", fixtures.tokenForGymManager(gym), null,
                    "{\"title\":\"Coach\",\"description\":\"IT\",\"requiredCount\":1}");
            assertThat(made.status()).as(made.body()).isEqualTo(201);
        }
        suspendGym(suspendedGym);

        var open = get("/api/positions/open", fixtures.tokenForCoach(liveCoach));
        assertThat(open.status()).isEqualTo(200);
        assertThat(open.body()).contains("\"gymId\":" + liveGym + ",")
                .doesNotContain("\"gymId\":" + suspendedGym + ",");
    }
}
