package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-19 (round 2): a suspended or unapproved coach or gym is
 * not found by <em>anyone</em> but admin and the account itself — other
 * coaches and other gyms included, not only clients — and every public page
 * under it is not found with it: profile, slots, packages, ratings, pricing,
 * portfolio, certifications, classes, tiers, positions, the gym's coaches and
 * its coaches' packages.
 *
 * <p>What keeps working: the account's own screens, admin, a gym reading its
 * own roster and its own coach's pages (suspended coach included), and a
 * client's own bookings, packages, memberships and class places with that
 * coach or gym — history, with the name still on it.
 *
 * <p>SuspendedHiddenFromDiscoveryIT is the client-only first round.
 */
class SuspendedBlockedForEveryoneIT extends IntegrationTestBase {

    private static final String[] COACH_PAGES = {
            "", "/packages", "/ratings", "/package-ratings", "/pricing", "/classes",
            "/working-hours", "/availability", "/availability/all", "/certifications", "/portfolio"};

    private static final String[] GYM_PAGES = {
            "", "/classes", "/membership-tiers", "/ratings", "/pricing", "/positions",
            "/coach-packages", "/coaches"};

    private Long liveCoach, suspendedCoach, pendingCoach;
    private Long liveGym, suspendedGym, pendingGym;
    private Long employingGym;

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

    private static String id(Long id) {
        return "\"id\":" + id + ",";
    }

    private void suspendCoach(Long coach) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = "
                + "(SELECT user_id FROM coach_profiles WHERE id = ?)", coach);
    }

    private void suspendGym(Long gym) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = "
                + "(SELECT manager_user_id FROM gyms WHERE id = ?)", gym);
    }

    @BeforeEach
    void accounts() {
        liveCoach = fixtures.coach();
        suspendedCoach = fixtures.coach();
        pendingCoach = fixtures.coach();
        jdbc.update("UPDATE coach_profiles SET approval_status = 'PENDING' WHERE id = ?", pendingCoach);
        liveGym = fixtures.gym();
        suspendedGym = fixtures.gym();
        pendingGym = fixtures.pendingGym();
        employingGym = fixtures.gym();
        fixtures.affiliate(suspendedCoach, employingGym);
    }

    /**
     * Every page the viewer can read on the live account must be not found on
     * the hidden one. Compared page by page, so a 404 here is the rule and not
     * a route the viewer could never reach anyway (a client has no positions).
     */
    private void assertHidden(String viewer, String token, String base, Long live, Long hidden, String[] pages) {
        List<String> reached = new ArrayList<>();
        for (String page : pages) {
            if (get(base + live + page, token).status() != 200) continue;
            reached.add(page);
            var reply = get(base + hidden + page, token);
            assertThat(reply.status()).as(viewer + " GET " + base + hidden + page + " " + reply.body())
                    .isEqualTo(404);
        }
        assertThat(reached).as(viewer + " reached the live account's profile").contains("");
    }

    private void assertOpen(String viewer, String token, String base, Long account, String... pages) {
        for (String page : pages) {
            var reply = get(base + account + page, token);
            assertThat(reply.status()).as(viewer + " GET " + base + account + page + " " + reply.body())
                    .isEqualTo(200);
        }
    }

    @Test
    @DisplayName("a suspended or unapproved coach's every public page is not found for clients, other coaches and other gyms")
    void coachPagesHiddenFromEveryone() {
        suspendCoach(suspendedCoach);
        String[][] viewers = {
                {"client", fixtures.tokenForClient(fixtures.client())},
                {"another coach", fixtures.tokenForCoach(liveCoach)},
                {"another gym", fixtures.tokenForGymManager(liveGym)}};
        for (String[] v : viewers) {
            assertHidden(v[0], v[1], "/api/coaches/", liveCoach, suspendedCoach, COACH_PAGES);
            assertHidden(v[0], v[1], "/api/coaches/", liveCoach, pendingCoach, COACH_PAGES);
        }
    }

    @Test
    @DisplayName("the unapproved coach themselves, admin, and a suspended coach's own gym still open the coach's pages")
    void coachPagesStillOpenToThemselvesAdminAndTheirGym() {
        suspendCoach(suspendedCoach);
        // A suspended account cannot sign in at all, so "the account itself"
        // is, in practice, one still awaiting approval.
        assertOpen("the pending coach", fixtures.tokenForCoach(pendingCoach), "/api/coaches/", pendingCoach,
                "", "/packages", "/availability", "/classes", "/certifications", "/portfolio");
        assertOpen("admin", fixtures.adminToken(), "/api/coaches/", suspendedCoach, COACH_PAGES);
        assertOpen("the employing gym", fixtures.tokenForGymManager(employingGym), "/api/coaches/",
                suspendedCoach, "", "/packages", "/availability", "/working-hours");
    }

    @Test
    @DisplayName("a gym's coach list shows its suspended coach to the gym and admin only")
    void rosterShowsSuspendedCoachToItsGymOnly() {
        fixtures.affiliate(liveCoach, employingGym);
        suspendCoach(suspendedCoach);
        Long livePackage = fixtures.coachPackage(liveCoach, new BigDecimal("900.00"));
        Long hiddenPackage = fixtures.coachPackage(suspendedCoach, new BigDecimal("900.00"));
        String roster = "/api/gyms/" + employingGym + "/coaches";
        String packages = "/api/gyms/" + employingGym + "/coach-packages";

        for (String token : new String[] {fixtures.tokenForGymManager(employingGym), fixtures.adminToken()}) {
            assertThat(get(roster, token).body()).contains(id(liveCoach)).contains(id(suspendedCoach));
            assertThat(get(packages, token).body()).contains(id(livePackage)).contains(id(hiddenPackage));
        }
        for (String token : new String[] {fixtures.tokenForGymManager(liveGym),
                fixtures.tokenForCoach(pendingCoach), fixtures.tokenForClient(fixtures.client())}) {
            var reply = get(roster, token);
            assertThat(reply.status()).isEqualTo(200);
            assertThat(reply.body()).contains(id(liveCoach)).doesNotContain(id(suspendedCoach));
            assertThat(get(packages, token).body()).contains(id(livePackage)).doesNotContain(id(hiddenPackage));
        }
    }

    @Test
    @DisplayName("a suspended or unapproved gym's every public page, and its classes, are not found for other gyms and coaches")
    void gymPagesHiddenFromEveryone() {
        Long liveClass = fixtures.classSchedule(liveGym, 5);
        Long hiddenClass = fixtures.classSchedule(suspendedGym, 5);
        suspendGym(suspendedGym);
        String[][] viewers = {
                {"client", fixtures.tokenForClient(fixtures.client())},
                {"a coach", fixtures.tokenForCoach(liveCoach)},
                {"another gym", fixtures.tokenForGymManager(employingGym)}};
        for (String[] v : viewers) {
            assertHidden(v[0], v[1], "/api/gyms/", liveGym, suspendedGym, GYM_PAGES);
            assertHidden(v[0], v[1], "/api/gyms/", liveGym, pendingGym, GYM_PAGES);
            assertThat(get("/api/classes/" + liveClass, v[1]).status()).isEqualTo(200);
            assertThat(get("/api/classes/" + hiddenClass, v[1]).status()).as(v[0]).isEqualTo(404);
        }
    }

    @Test
    @DisplayName("admin, and an unapproved gym itself, still open the gym's pages and classes")
    void gymPagesStillOpenToItselfAndAdmin() {
        Long hiddenClass = fixtures.classSchedule(suspendedGym, 5);
        suspendGym(suspendedGym);
        String admin = fixtures.adminToken();
        assertOpen("admin", admin, "/api/gyms/", suspendedGym,
                "", "/classes", "/membership-tiers", "/coaches", "/coach-packages", "/ratings");
        assertThat(get("/api/classes/" + hiddenClass, admin).status()).isEqualTo(200);
        // The gym itself: one awaiting approval, as a suspended one cannot sign in.
        Long pendingClass = fixtures.classSchedule(pendingGym, 5);
        assertOpen("the pending gym", fixtures.tokenForGymManager(pendingGym), "/api/gyms/", pendingGym,
                "", "/classes", "/membership-tiers", "/coaches", "/coach-packages", "/ratings");
        assertThat(get("/api/classes/" + pendingClass, fixtures.tokenForGymManager(pendingGym)).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("a client's own bookings, packages, memberships and class places with a suspended coach and gym still load, names included")
    void clientHistoryStillLoads() {
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        Long coach = liveCoach;
        Long gym = liveGym;
        var session = fixtures.paidSessionFor(coach, new BigDecimal("500.00"),
                com.example.fitlink.payment.model.SettlementStatus.HELD, java.time.LocalTime.of(9, 0));
        jdbc.update("UPDATE bookings SET client_profile_id = ? WHERE id = ?", client, session.bookingId());
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        assertThat(post("/api/client-packages/purchase", token, null, "{\"clientProfileId\":" + client
                + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        assertThat(post("/api/client-memberships/purchase", token, null, "{\"clientProfileId\":" + client
                + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);
        Long classId = fixtures.classSchedule(gym, 5);
        assertThat(post("/api/classes/" + classId + "/registrations", token, null,
                "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"VISA\"}").status()).isEqualTo(201);

        String coachName = jdbc.queryForObject("SELECT u.full_name FROM users u JOIN coach_profiles c "
                + "ON c.user_id = u.id WHERE c.id = ?", String.class, coach);
        String gymName = jdbc.queryForObject("SELECT business_name FROM gyms WHERE id = ?", String.class, gym);
        suspendCoach(coach);
        suspendGym(gym);

        var bookings = get("/api/bookings/client/" + client, token);
        assertThat(bookings.status()).as(bookings.body()).isEqualTo(200);
        assertThat(bookings.body()).contains(coachName);
        var packages = get("/api/clients/" + client + "/packages", token);
        assertThat(packages.status()).as(packages.body()).isEqualTo(200);
        assertThat(packages.body()).contains(coachName);
        var memberships = get("/api/clients/" + client + "/memberships", token);
        assertThat(memberships.status()).as(memberships.body()).isEqualTo(200);
        assertThat(memberships.body()).contains(gymName);
        var places = get("/api/clients/" + client + "/class-registrations", token);
        assertThat(places.status()).as(places.body()).isEqualTo(200);
        assertThat(places.body()).contains(gymName);
    }
}
