package com.example.fitlink.it;

import com.example.fitlink.it.support.Fixtures.Session;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-19 (interactions): nobody does anything with a suspended
 * coach, gym or client — not only find them. Every write that targets one, or
 * a record one is party to, is refused as not found, with an error code naming
 * the kind of account so the app can say "not available on FitLink".
 *
 * <p>Both directions: a client acting on a suspended coach or gym, and a coach
 * or gym acting on a suspended client.
 *
 * <p>What still works: admin; a gym managing its own suspended coach; and the
 * ways out of an existing relationship that protect somebody's money — a
 * client cancelling or disputing a session with a suspended coach, a coach
 * handing back a suspended client's session.
 *
 * <p>Suspended here is set straight on {@code users.status}, not through the
 * admin endpoint, so the suspension cascade (which cancels and refunds future
 * sessions) does not run: that leaves the existing bookings in place, which is
 * the case these rules are about.
 */
class SuspendedInteractionsBlockedIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("500.00");

    private void suspendCoach(Long coach) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = "
                + "(SELECT user_id FROM coach_profiles WHERE id = ?)", coach);
    }

    private void suspendGym(Long gym) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = "
                + "(SELECT manager_user_id FROM gyms WHERE id = ?)", gym);
    }

    private void suspendClient(Long client) {
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = "
                + "(SELECT user_id FROM client_profiles WHERE id = ?)", client);
    }

    private HttpReply put(String path, String token, String json) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + token)
                            .PUT(java.net.http.HttpRequest.BodyPublishers.ofString(json)).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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

    private static void assertUnavailable(String what, HttpReply reply, String code) {
        assertThat(reply.status()).as(what + " " + reply.body()).isEqualTo(404);
        assertThat(reply.body()).as(what).contains("\"error\":\"" + code + "\"");
    }

    private String bookingStatus(Long bookingId) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
    }

    private String paymentStatus(Long paymentId) {
        return jdbc.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentId);
    }

    /** A session that has already happened — the kind a client rates or reports. */
    private Session completedSession(Long coach, int hour) {
        Session s = fixtures.paidSessionFor(coach, PRICE, SettlementStatus.HELD, LocalTime.of(hour, 0));
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", s.bookingId());
        return s;
    }

    // ── a client, and a suspended coach ─────────────────────────────────────

    @Test
    @DisplayName("a client cannot book, buy from, queue for, rate, reschedule with or ask a plan of a suspended coach")
    void clientWritesToSuspendedCoachRefused() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 1);
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("900.00"));
        Session upcoming = fixtures.paidSessionFor(coach, PRICE, SettlementStatus.HELD, LocalTime.of(8, 0));
        Session done = completedSession(coach, 12);
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        String upcomingToken = fixtures.tokenForClient(upcoming.clientProfileId());
        String doneToken = fixtures.tokenForClient(done.clientProfileId());
        suspendCoach(coach);

        assertUnavailable("book", post("/api/bookings", token, null, "{\"clientProfileId\":" + client
                + ",\"availabilitySlotId\":" + slot + ",\"sessionType\":\"IN_PERSON\",\"paymentMethod\":\"VISA\"}"),
                "COACH_UNAVAILABLE");
        assertUnavailable("buy a package", post("/api/client-packages/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}"),
                "COACH_UNAVAILABLE");
        assertUnavailable("join the waitlist", post("/api/waitlist/slots/" + slot, token, null, "{}"),
                "COACH_UNAVAILABLE");
        assertUnavailable("reschedule", post("/api/bookings/" + upcoming.bookingId() + "/reschedule-requests",
                upcomingToken, null, "{\"proposedSlotId\":" + slot + "}"), "COACH_UNAVAILABLE");
        assertUnavailable("rate", post("/api/bookings/" + done.bookingId() + "/rating", doneToken, null,
                "{\"clientProfileId\":" + done.clientProfileId() + ",\"stars\":5}"), "COACH_UNAVAILABLE");
        assertUnavailable("ask for a workout plan", post("/api/clients/" + done.clientProfileId()
                + "/workout-plan-requests/bookings/" + done.bookingId(), doneToken, null, "{}"), "COACH_UNAVAILABLE");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE client_profile_id = ?",
                Integer.class, client)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM client_packages WHERE client_profile_id = ?",
                Integer.class, client)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM coach_ratings WHERE booking_id = ?",
                Integer.class, done.bookingId())).isZero();
    }

    @Test
    @DisplayName("a client with a session booked with a suspended coach can still cancel it, and report one that happened")
    void clientCanStillCancelAndDispute() {
        Long coach = fixtures.coach();
        Session upcoming = fixtures.paidSessionFor(coach, PRICE, SettlementStatus.HELD, LocalTime.of(8, 0));
        Session done = completedSession(coach, 12);
        suspendCoach(coach);

        var cancel = patch("/api/bookings/" + upcoming.bookingId() + "/cancel",
                fixtures.tokenForClient(upcoming.clientProfileId()), null);
        assertThat(cancel.status()).as(cancel.body()).isEqualTo(200);
        assertThat(bookingStatus(upcoming.bookingId())).isEqualTo("CANCELLED");
        assertThat(paymentStatus(upcoming.paymentId())).as("refunded").startsWith("REFUNDED");

        var dispute = post("/api/disputes", fixtures.tokenForClient(done.clientProfileId()), null,
                "{\"bookingId\":" + done.bookingId() + ",\"reason\":\"the coach never came\"}");
        assertThat(dispute.status()).as(dispute.body()).isEqualTo(201);
    }

    // ── a client or coach, and a suspended gym ──────────────────────────────

    @Test
    @DisplayName("nobody registers for, buys from, applies to or joins a suspended gym")
    void writesToSuspendedGymRefused() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        String gymToken = fixtures.tokenForGymManager(gym);
        var position = post("/api/gyms/" + gym + "/positions", gymToken, null,
                "{\"title\":\"Coach\",\"description\":\"IT\",\"requiredCount\":1}");
        assertThat(position.status()).as(position.body()).isEqualTo(201);
        Long positionId = jdbc.queryForObject("SELECT id FROM gym_positions WHERE gym_id = ?", Long.class, gym);
        Long invited = fixtures.coach();
        var invitation = post("/api/gyms/" + gym + "/invitations", gymToken, null,
                "{\"coachProfileId\":" + invited + ",\"message\":\"join us\"}");
        assertThat(invitation.status()).as(invitation.body()).isEqualTo(200);
        Long invitationId = jdbc.queryForObject("SELECT id FROM gym_invitations WHERE gym_id = ?", Long.class, gym);
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        Long applicant = fixtures.coach();
        suspendGym(gym);

        assertUnavailable("register for a class", post("/api/classes/" + classId + "/registrations", token, null,
                "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"VISA\"}"), "GYM_UNAVAILABLE");
        assertUnavailable("join a class waitlist", post("/api/waitlist/classes/" + classId, token, null, "{}"),
                "GYM_UNAVAILABLE");
        assertUnavailable("buy a membership", post("/api/client-memberships/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}"),
                "GYM_UNAVAILABLE");
        assertUnavailable("apply to a position", post("/api/positions/" + positionId + "/applications",
                fixtures.tokenForCoach(applicant), null, "{}"), "GYM_UNAVAILABLE");
        assertUnavailable("accept an invitation", patch("/api/invitations/" + invitationId + "/respond",
                fixtures.tokenForCoach(invited), "{\"decision\":\"ACCEPTED\"}"), "GYM_UNAVAILABLE");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_registrations WHERE client_profile_id = ?",
                Integer.class, client)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM coach_applications", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT affiliated_gym_id FROM coach_profiles WHERE id = ?",
                Long.class, invited)).isNull();
    }

    @Test
    @DisplayName("a gym still manages its own suspended coach")
    void gymStillManagesItsSuspendedCoach() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long slot = fixtures.slot(coach, 1);
        suspendCoach(coach);

        var removeSlot = delete("/api/coaches/" + coach + "/availability/" + slot, fixtures.tokenForGymManager(gym));
        assertThat(removeSlot.status()).as(removeSlot.body()).isIn(200, 204);

        // …but another gym cannot so much as invite them.
        Long other = fixtures.gym();
        assertUnavailable("invite", post("/api/gyms/" + other + "/invitations", fixtures.tokenForGymManager(other),
                null, "{\"coachProfileId\":" + coach + ",\"message\":\"join us\"}"), "COACH_UNAVAILABLE");
    }

    // ── a coach or gym, and a suspended client ──────────────────────────────

    @Test
    @DisplayName("a coach cannot introduce themselves to, write a note on, or open a suspended client")
    void coachWritesToSuspendedClientRefused() {
        Long coach = fixtures.coach();
        Session done = completedSession(coach, 12);
        Long prospect = fixtures.openClient();
        String coachToken = fixtures.tokenForCoach(coach);
        assertThat(get("/api/clients/" + done.clientProfileId(), coachToken).status())
                .as("reachable before").isEqualTo(200);
        suspendClient(done.clientProfileId());
        suspendClient(prospect);

        assertUnavailable("introduce", post("/api/coaches/" + coach + "/inquiries", coachToken, null,
                "{\"clientProfileId\":" + prospect + ",\"message\":\"hello\"}"), "CLIENT_UNAVAILABLE");
        assertUnavailable("session note", put("/api/bookings/" + done.bookingId() + "/session-note", coachToken,
                "{\"noteText\":\"good work\"}"), "CLIENT_UNAVAILABLE");
        assertUnavailable("open the profile", get("/api/clients/" + done.clientProfileId(), coachToken),
                "CLIENT_UNAVAILABLE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM coach_inquiries", Integer.class)).isZero();
    }

    @Test
    @DisplayName("a coach can still hand back a suspended client's session, and the client is refunded")
    void coachCanStillCancelForSuspendedClient() {
        Long coach = fixtures.coach();
        Session upcoming = fixtures.paidSessionFor(coach, PRICE, SettlementStatus.HELD, LocalTime.of(8, 0));
        suspendClient(upcoming.clientProfileId());

        var cancel = patch("/api/bookings/" + upcoming.bookingId() + "/coach-cancel",
                fixtures.tokenForCoach(coach), null);
        assertThat(cancel.status()).as(cancel.body()).isEqualTo(200);
        assertThat(bookingStatus(upcoming.bookingId())).isEqualTo("CANCELLED");
        assertThat(paymentStatus(upcoming.paymentId())).as("refunded").startsWith("REFUNDED");
    }

    // ── admin ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("admin still reaches a suspended client, and once reinstated a coach can be booked again")
    void adminUnaffected() {
        Long client = fixtures.client();
        suspendClient(client);
        String admin = fixtures.adminToken();
        assertThat(get("/api/clients/" + client, admin).status()).isEqualTo(200);

        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 1);
        suspendCoach(coach);
        Long coachUser = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        var reinstate = patch("/api/admin/users/" + coachUser + "/status", admin, "{\"status\":\"ACTIVE\"}");
        assertThat(reinstate.status()).as(reinstate.body()).isEqualTo(200);

        Long booker = fixtures.client();
        var booking = post("/api/bookings", fixtures.tokenForClient(booker), null, "{\"clientProfileId\":" + booker
                + ",\"availabilitySlotId\":" + slot + ",\"sessionType\":\"IN_PERSON\",\"paymentMethod\":\"VISA\"}");
        assertThat(booking.status()).as(booking.body()).isEqualTo(201);
    }
}
