package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FL-06 and FL-10 (audit 2026-09-18), with the owner's rules of the same day:
 * coach sign-up is open but nothing is open to a coach until FitLink approves
 * them, and in the client directory a coach sees a client's phone number only
 * once that client has bought from them.
 */
class ApprovalAndDirectoryIT extends IntegrationTestBase {

    private static final String PHONE = "01011112222";

    @Autowired private BookingService bookingService;

    private Long clientWithPhone() {
        Long client = fixtures.openClient();
        jdbc.update("UPDATE users SET phone_number = ?, date_of_birth = '1990-01-01' "
                + "WHERE id = (SELECT user_id FROM client_profiles WHERE id = ?)", PHONE, client);
        return client;
    }

    private void pending(Long coach) {
        jdbc.update("UPDATE coach_profiles SET approval_status = 'PENDING' WHERE id = ?", coach);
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

    // ── directory ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Directory: no date of birth for anyone, and no phone for a coach the client never bought from")
    void strangerCoachSeesNoPhoneOrBirthDate() {
        Long client = clientWithPhone();
        var dir = get("/api/clients/search", fixtures.tokenForCoach(fixtures.coach()));

        assertThat(dir.status()).isEqualTo(200);
        assertThat(dir.body()).contains("\"id\":" + client + ",");
        assertThat(dir.body()).doesNotContain(PHONE).doesNotContain("1990-01-01");
    }

    @Test
    @DisplayName("Directory: a client who booked a session with this coach shows their phone to that coach only")
    void phoneUnlocksAfterABooking() {
        Long client = clientWithPhone();
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 1);
        Long bookingId = inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();

        assertThat(get("/api/clients/search", fixtures.tokenForCoach(coach)).body()).contains(PHONE);
        assertThat(get("/api/clients/search", fixtures.tokenForCoach(fixtures.coach())).body()).doesNotContain(PHONE);

        // A cancelled booking is not a purchase.
        patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null);
        assertThat(get("/api/clients/search", fixtures.tokenForCoach(coach)).body()).doesNotContain(PHONE);
    }

    @Test
    @DisplayName("Directory: a client who blocked introductions is not listed at all")
    void optedOutClientIsHidden() {
        Long client = clientWithPhone();
        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", client);

        assertThat(get("/api/clients/search", fixtures.tokenForCoach(fixtures.coach())).body())
                .doesNotContain("\"id\":" + client + ",");
    }

    // ── prospective clients ───────────────────────────────────────────────

    @Test
    @DisplayName("An approved coach can read an open client's profile, health notes and progress — without the phone")
    void approvedCoachReadsOpenProspect() {
        Long client = clientWithPhone();
        post("/api/clients/" + client + "/health/notes", fixtures.tokenForClient(client), null,
                "{\"noteType\":\"INJURY\",\"description\":\"shoulder\"}");
        String coach = fixtures.tokenForCoach(fixtures.coach());

        var detail = get("/api/clients/" + client, coach);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body()).doesNotContain(PHONE).doesNotContain("1990-01-01");
        assertThat(get("/api/clients/" + client + "/health/notes", coach).status()).isEqualTo(200);
        assertThat(get("/api/clients/" + client + "/health/notes", coach).body()).contains("shoulder");
        assertThat(get("/api/clients/" + client + "/health/metrics", coach).status()).isEqualTo(200);

        // Reading is all a prospect gives: no writing on their record.
        var write = post("/api/clients/" + client + "/health/notes", coach, null,
                "{\"noteType\":\"INJURY\",\"description\":\"planted\"}");
        assertThat(write.status()).isIn(403, 404);
    }

    @Test
    @DisplayName("A client closed to inquiries, and any pending coach or gym, cannot read a prospect's health data")
    void closedClientAndOthersStayPrivate() {
        Long closed = clientWithPhone();
        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", closed);
        Long open = fixtures.openClient();
        Long pendingCoach = fixtures.coach();
        pending(pendingCoach);

        assertThat(get("/api/clients/" + closed + "/health/notes", fixtures.tokenForCoach(fixtures.coach())).status())
                .isEqualTo(404);
        assertThat(get("/api/clients/" + open + "/health/notes", fixtures.tokenForCoach(pendingCoach)).status())
                .isEqualTo(404);
        assertThat(get("/api/clients/" + open + "/health/notes", fixtures.tokenForGymManager(fixtures.gym())).status())
                .isEqualTo(404);
        assertThat(get("/api/clients/" + open + "/health/notes", fixtures.tokenForClient(fixtures.client())).status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("Once the client books with the coach, the detail page shows that coach the phone")
    void detailPhoneUnlocksAfterBooking() {
        Long client = clientWithPhone();
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 1);
        inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA")));

        assertThat(get("/api/clients/" + client, fixtures.tokenForCoach(coach)).body()).contains(PHONE);
    }

    // ── approval ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("A pending coach cannot browse clients or send an introduction")
    void pendingCoachCannotReachClients() {
        Long coach = fixtures.coach();
        pending(coach);
        Long client = fixtures.openClient();

        assertThat(get("/api/clients/search", fixtures.tokenForCoach(coach)).status()).isEqualTo(409);
        var intro = post("/api/coaches/" + coach + "/inquiries", fixtures.tokenForCoach(coach), null,
                "{\"clientProfileId\":" + client + ",\"message\":\"hello\"}");
        assertThat(intro.status()).isEqualTo(409);
    }

    @Test
    @DisplayName("A gym still awaiting approval cannot browse clients either (RV-03)")
    void pendingGymCannotBrowseClients() {
        Long gym = fixtures.pendingGym();
        assertThat(get("/api/clients/search", fixtures.tokenForGymManager(gym)).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("A pending coach cannot publish a slot, and cannot be booked")
    void pendingCoachCannotSellSessions() {
        Long coach = fixtures.coach();
        Long existingSlot = fixtures.slot(coach, 1);
        pending(coach);
        String date = LocalDate.now().plusDays(10).toString();

        var slot = post("/api/coaches/" + coach + "/availability", fixtures.tokenForCoach(coach), null,
                "{\"slotDate\":\"" + date + "\",\"startTime\":\"10:00\",\"endTime\":\"11:00\",\"deliveryMode\":\"IN_PERSON\"}");
        assertThat(slot.status()).isEqualTo(409);

        Long client = fixtures.client();
        Attempt<Long> booked;
        try {
            booked = new Attempt<>(inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                    client, existingSlot, "IN_PERSON", null, null, null, null, false, false, "VISA")).id()), null);
        } catch (Throwable t) {
            booked = new Attempt<>(null, t);
        }
        assertThat(booked.succeeded()).isFalse();
    }

    @Test
    @DisplayName("A package made while approved cannot be bought once the coach is no longer approved")
    void packageOfUnapprovedCoachCannotBeBought() {
        Long coach = fixtures.coach();
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("1000.00"));
        jdbc.update("UPDATE coach_profiles SET approval_status = 'REJECTED' WHERE id = ?", coach);
        Long client = fixtures.client();

        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(client), "k-" + pkg,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).isEqualTo(409);
    }
}
