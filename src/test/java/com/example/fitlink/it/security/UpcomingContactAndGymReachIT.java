package com.example.fitlink.it.security;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner decisions of 2026-09-18, round 2.
 *
 * <ol>
 *   <li>A coach with an upcoming booking sees the client's name and phone on
 *       that booking; once it is cancelled the phone is gone. The client's
 *       record (profile, health notes, progress) still opens only through a
 *       completed session or a package — CompletedBookingAccessIT.</li>
 *   <li>Gyms follow the same rules: a session at the gym counts once it is
 *       COMPLETED, a class place once ATTENDED, a membership while it is a
 *       real purchase (not a rejected cash sale, not refunded in full). An
 *       upcoming session or class place shows the phone on that booking or
 *       roster row only. Nothing cancelled counts for anything.</li>
 *   <li>A coach affiliated with a gym reaches no client through the gym's
 *       relationships — only through their own sessions and packages.</li>
 * </ol>
 *
 * <p>Clients are closed to coach inquiries unless a test says otherwise, so the
 * prospect-read rule is never what lets anybody in.
 */
class UpcomingContactAndGymReachIT extends IntegrationTestBase {

    private static final AtomicInteger PHONES = new AtomicInteger();

    @Autowired private BookingService bookingService;
    @Autowired private ClassRegistrationService classRegistrationService;

    /** A closed client with a phone number of their own; returns {id, phone}. */
    private Object[] clientWithPhone(boolean open) {
        Long client = open ? fixtures.openClient() : fixtures.client();
        String phone = String.format("0122%07d", PHONES.incrementAndGet() + (int) (System.nanoTime() % 1_000_000));
        jdbc.update("UPDATE users SET phone_number = ? "
                + "WHERE id = (SELECT user_id FROM client_profiles WHERE id = ?)", phone, client);
        return new Object[]{client, phone};
    }

    private Long book(Long client, Long coach, LocalTime at) {
        Long slot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, at);
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();
    }

    private void complete(Long bookingId) {
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", bookingId);
    }

    private Long registerForClass(Long client, Long classId) {
        inTransaction(() -> classRegistrationService.register(classId, client, null, "VISA", null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", Long.class, classId, client);
    }

    private Long buyMembership(Long client, Long gym) {
        Long tier = fixtures.membershipTier(gym, new BigDecimal("300.00"));
        var bought = post("/api/client-memberships/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}");
        assertThat(bought.status()).as(bought.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ? "
                + "AND membership_tier_id = ?", Long.class, client, tier);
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

    // ── rule 1: the booking's own coach ─────────────────────────────────────

    @Test
    @DisplayName("Coach: an upcoming booking shows the client's phone on the booking, not the client's record")
    void upcomingBookingShowsPhoneToItsCoach() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach, LocalTime.of(9, 0));
        String asCoach = fixtures.tokenForCoach(coach);

        var one = get("/api/bookings/" + bookingId, asCoach);
        assertThat(one.status()).isEqualTo(200);
        assertThat(one.body()).contains("\"clientPhoneNumber\":\"" + phone + "\"")
                .contains("\"clientProfileReachable\":false");
        assertThat(get("/api/bookings/coach/" + coach, asCoach).body()).contains(phone);

        // Still not the record.
        assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client + "/health/notes", asCoach).status()).isEqualTo(404);

        // Another coach sees nothing, and the client sees no phone of theirs echoed back.
        assertThat(get("/api/bookings/" + bookingId, fixtures.tokenForCoach(fixtures.coach())).status())
                .isIn(403, 404);
        assertThat(get("/api/bookings/" + bookingId, fixtures.tokenForClient(client)).body())
                .doesNotContain(phone);
    }

    @Test
    @DisplayName("Coach: once the booking is cancelled the phone is gone from it")
    void cancelledBookingHidesPhone() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach, LocalTime.of(9, 0));
        assertThat(patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null).status())
                .isEqualTo(200);

        String asCoach = fixtures.tokenForCoach(coach);
        var one = get("/api/bookings/" + bookingId, asCoach);
        assertThat(one.status()).isEqualTo(200);
        assertThat(one.body()).doesNotContain(phone).contains("\"clientProfileReachable\":false");
        assertThat(get("/api/bookings/coach/" + coach, asCoach).body()).doesNotContain(phone);
    }

    @Test
    @DisplayName("Coach: a completed booking keeps the phone and opens the client's record")
    void completedBookingShowsPhoneAndIsReachable() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach, LocalTime.of(9, 0));
        complete(bookingId);
        String asCoach = fixtures.tokenForCoach(coach);

        assertThat(get("/api/bookings/" + bookingId, asCoach).body())
                .contains(phone).contains("\"clientProfileReachable\":true");
        assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Coach: a rejected cash package is no relationship; a live one is, and says so on the client list")
    void rejectedPackageGrantsNothing() {
        Long client = (Long) clientWithPhone(false)[0];
        Long coach = fixtures.coach();
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("1000.00"));
        var bought = post("/api/client-packages/purchase", fixtures.tokenForClient(client), "k-" + pkg,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}");
        assertThat(bought.status()).isEqualTo(201);
        String asCoach = fixtures.tokenForCoach(coach);

        assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(200);
        assertThat(get("/api/coaches/" + coach + "/package-clients", asCoach).body())
                .contains("\"clientProfileReachable\":true");

        jdbc.update("UPDATE client_packages SET payment_confirmation_status = 'REJECTED' "
                + "WHERE client_profile_id = ?", client);
        assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(404);
        assertThat(get("/api/coaches/" + coach + "/package-clients", asCoach).body())
                .contains("\"clientProfileReachable\":false");
    }

    // ── rule 2: the gym ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Gym: an upcoming session with its coach shows the phone on the booking, not the record")
    void gymUpcomingBookingShowsPhoneOnly() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long bookingId = book(client, coach, LocalTime.of(9, 0));
        String asGym = fixtures.tokenForGymManager(gym);

        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client + "/health/notes", asGym).status()).isEqualTo(404);
        var one = get("/api/bookings/" + bookingId, asGym);
        assertThat(one.status()).isEqualTo(200);
        assertThat(one.body()).contains(phone).contains("\"clientProfileReachable\":false");
        assertThat(get("/api/bookings/coach/" + coach, asGym).body()).contains(phone);

        complete(bookingId);
        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(200);
        assertThat(get("/api/bookings/" + bookingId, asGym).body()).contains("\"clientProfileReachable\":true");
    }

    @Test
    @DisplayName("Gym: a cancelled session grants nothing and shows no phone")
    void gymCancelledBookingGrantsNothing() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long bookingId = book(client, coach, LocalTime.of(9, 0));
        patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null);
        String asGym = fixtures.tokenForGymManager(gym);

        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(404);
        assertThat(get("/api/bookings/" + bookingId, asGym).body()).doesNotContain(phone);
    }

    @Test
    @DisplayName("Gym: a class place shows the phone on the roster; only an attended one opens the record")
    void gymClassPlace() {
        Object[] c = clientWithPhone(false);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Object[] other = clientWithPhone(false);
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long reg = registerForClass(client, classId);
        Long otherReg = registerForClass((Long) other[0], classId);
        jdbc.update("UPDATE class_registrations SET status = 'CANCELLED' WHERE id = ?", otherReg);
        String asGym = fixtures.tokenForGymManager(gym);

        var roster = get("/api/classes/" + classId + "/registrations", asGym);
        assertThat(roster.status()).isEqualTo(200);
        assertThat(roster.body()).contains(phone).doesNotContain((String) other[1]);
        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + other[0], asGym).status()).isEqualTo(404);

        jdbc.update("UPDATE class_registrations SET status = 'COMPLETED' WHERE id = ?", reg);
        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(200);
        assertThat(get("/api/classes/" + classId + "/registrations", asGym).body())
                .contains("\"clientProfileReachable\":true");
    }

    @Test
    @DisplayName("Gym: a membership counts while it is a real purchase — not rejected, not refunded in full")
    void gymMembership() {
        Long client = (Long) clientWithPhone(false)[0];
        Long gym = fixtures.gym();
        Long membership = buyMembership(client, gym);
        String asGym = fixtures.tokenForGymManager(gym);

        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(200);
        assertThat(get("/api/gyms/" + gym + "/membership-purchases", asGym).body())
                .contains("\"clientProfileReachable\":true");

        // A partial refund leaves a purchase standing.
        Long clientUser = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
        jdbc.update("INSERT INTO disputes (client_membership_id, raised_by_user_id, reason, status, refund_issued, "
                + "paid_amount, refund_percentage, refund_amount) VALUES (?, ?, 'x', 'RESOLVED', true, 300, 50, 150)",
                membership, clientUser);
        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(200);

        // Refunded in full, it is not.
        jdbc.update("UPDATE disputes SET refund_percentage = 100, refund_amount = 300 WHERE client_membership_id = ?",
                membership);
        assertThat(get("/api/clients/" + client, asGym).status()).isEqualTo(404);
        assertThat(get("/api/gyms/" + gym + "/membership-purchases", asGym).body())
                .contains("\"clientProfileReachable\":false");

        // Nor is a cash sale the gym turned down.
        Long other = (Long) clientWithPhone(false)[0];
        buyMembership(other, gym);
        jdbc.update("UPDATE client_memberships SET payment_confirmation_status = 'REJECTED' "
                + "WHERE client_profile_id = ?", other);
        assertThat(get("/api/clients/" + other, asGym).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("Gym directory: the phone follows the same rule — a cancelled class place is no purchase")
    void gymDirectoryPhone() {
        Object[] c = clientWithPhone(true);
        Long client = (Long) c[0];
        String phone = (String) c[1];
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long reg = registerForClass(client, classId);
        String asGym = fixtures.tokenForGymManager(gym);

        assertThat(get("/api/clients/search", asGym).body()).contains(phone);
        jdbc.update("UPDATE class_registrations SET status = 'CANCELLED' WHERE id = ?", reg);
        assertThat(get("/api/clients/search", asGym).body()).doesNotContain(phone);
    }

    // ── rule 2: the gym's coaches ───────────────────────────────────────────

    @Test
    @DisplayName("An affiliated coach reaches no client through the gym — membership, class, or a colleague's session")
    void affiliatedCoachGetsNothingThroughTheGym() {
        Long gym = fixtures.gym();
        Long colleague = fixtures.coach();
        Long coach = fixtures.coach();
        fixtures.affiliate(colleague, gym);
        fixtures.affiliate(coach, gym);
        String asCoach = fixtures.tokenForCoach(coach);

        for (boolean open : new boolean[]{false, true}) {
            Object[] c = clientWithPhone(open);
            Long client = (Long) c[0];
            String phone = (String) c[1];
            buyMembership(client, gym);
            Long classId = fixtures.classSchedule(gym, 5);
            jdbc.update("UPDATE class_registrations SET status = 'COMPLETED' WHERE id = ?",
                    registerForClass(client, classId));
            Long colleagueBooking = book(client, colleague, open ? LocalTime.of(11, 0) : LocalTime.of(9, 0));
            complete(colleagueBooking);

            if (!open) {
                assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(404);
                assertThat(get("/api/clients/" + client + "/health/notes", asCoach).status()).isEqualTo(404);
                assertThat(get("/api/clients/" + client + "/memberships", asCoach).status()).isEqualTo(404);
            } else {
                // An open client is a prospect to any approved coach — still no phone.
                assertThat(get("/api/clients/" + client, asCoach).body()).doesNotContain(phone);
                assertThat(get("/api/clients/search", asCoach).body()).doesNotContain(phone);
            }
            assertThat(get("/api/bookings/" + colleagueBooking, asCoach).status()).isIn(403, 404);
            assertThat(get("/api/classes/" + classId + "/registrations", asCoach).status()).isIn(403, 404);
        }
    }
}
