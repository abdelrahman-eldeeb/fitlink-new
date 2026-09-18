package com.example.fitlink.it.security;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FL-17, with the owner's answer of 2026-09-18: only a COMPLETED booking makes
 * a coach one of the client's providers. A booking that is still upcoming, or
 * was cancelled, gives no blanket access to the client's record — packages
 * still do, as before.
 *
 * <p>A coach preparing an upcoming session still needs the client's injury and
 * medical notes to build the plan, so those are reachable through the booking
 * itself ({@code GET /api/bookings/{id}/health-notes}), for that booking's
 * coach, while it is not cancelled.
 *
 * <p>Every client here is closed to coach inquiries, so the prospect-read rule
 * cannot be what lets a coach in.
 */
class CompletedBookingAccessIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;

    private Long closedClientWithNote() {
        Long client = fixtures.client();
        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", client);
        var note = post("/api/clients/" + client + "/health/notes", fixtures.tokenForClient(client), null,
                "{\"noteType\":\"INJURY\",\"description\":\"left knee ligament\"}");
        assertThat(note.status()).isEqualTo(201);
        return client;
    }

    private Long book(Long client, Long coach) {
        Long slot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, null, false, false, "CASH"))).id();
    }

    private void complete(Long bookingId) {
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", bookingId);
    }

    private HttpReply get(String path, String token) {
        return call("GET", path, token, null);
    }

    private HttpReply put(String path, String token, String json) {
        return call("PUT", path, token, json);
    }

    private HttpReply call(String method, String path, String token, String json) {
        try {
            var b = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .method(method, json == null ? java.net.http.HttpRequest.BodyPublishers.noBody()
                            : java.net.http.HttpRequest.BodyPublishers.ofString(json));
            var r = java.net.http.HttpClient.newHttpClient().send(b.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("An upcoming (CONFIRMED) booking alone does not open the client's record to the coach")
    void confirmedBookingAloneGrantsNothing() {
        Long client = closedClientWithNote();
        Long coach = fixtures.coach();
        book(client, coach);
        String asCoach = fixtures.tokenForCoach(coach);

        assertThat(get("/api/clients/" + client + "/health/notes", asCoach).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client + "/health/metrics", asCoach).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + client + "/packages", asCoach).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("A COMPLETED booking makes the coach one of the client's providers")
    void completedBookingGrantsAccess() {
        Long client = closedClientWithNote();
        Long coach = fixtures.coach();
        complete(book(client, coach));
        String asCoach = fixtures.tokenForCoach(coach);

        var notes = get("/api/clients/" + client + "/health/notes", asCoach);
        assertThat(notes.status()).isEqualTo(200);
        assertThat(notes.body()).contains("left knee ligament");
        assertThat(get("/api/clients/" + client + "/health/metrics", asCoach).status()).isEqualTo(200);
        assertThat(get("/api/clients/" + client, asCoach).status()).isEqualTo(200);

        // The same coach's other client is still nobody's business.
        assertThat(get("/api/clients/" + closedClientWithNote() + "/health/notes", asCoach).status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("A cancelled booking grants nothing, even after the coach has seen it")
    void cancelledBookingGrantsNothing() {
        Long client = closedClientWithNote();
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach);
        assertThat(patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null).status())
                .isEqualTo(200);

        String asCoach = fixtures.tokenForCoach(coach);
        assertThat(get("/api/clients/" + client + "/health/notes", asCoach).status()).isEqualTo(404);
        assertThat(get("/api/bookings/" + bookingId + "/health-notes", asCoach).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("A package still grants access, with no booking at all")
    void packageStillGrantsAccess() {
        Long client = closedClientWithNote();
        Long coach = fixtures.coach();
        Long pkg = fixtures.coachPackage(coach, new BigDecimal("1000.00"));
        var bought = post("/api/client-packages/purchase", fixtures.tokenForClient(client), "k-" + pkg,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"CASH\"}");
        assertThat(bought.status()).isEqualTo(201);

        assertThat(get("/api/clients/" + client + "/health/notes", fixtures.tokenForCoach(coach)).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("The plan editor still works for an upcoming booking — booking, injury notes, plan; then the session note")
    void planEditorWorksForConfirmedBooking() {
        Long client = closedClientWithNote();
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach);
        String asCoach = fixtures.tokenForCoach(coach);

        assertThat(get("/api/bookings/" + bookingId, asCoach).status()).isEqualTo(200);

        var notes = get("/api/bookings/" + bookingId + "/health-notes", asCoach);
        assertThat(notes.status()).isEqualTo(200);
        assertThat(notes.body()).contains("left knee ligament");

        var plan = put("/api/coaches/" + coach + "/bookings/" + bookingId + "/workout-plan", asCoach,
                "{\"name\":\"Knee-safe day\",\"notes\":null,\"exercises\":[{\"name\":\"Glute bridge\","
                        + "\"sets\":3,\"reps\":12,\"restSeconds\":60,\"notes\":null,\"orderIndex\":0}]}");
        assertThat(plan.status()).isEqualTo(200);
        assertThat(get("/api/bookings/" + bookingId + "/workout-plan", asCoach).status()).isEqualTo(200);

        // A session note is written after the session (BookingServiceImpl
        // refuses one on an upcoming booking), and by then it is completed.
        complete(bookingId);
        assertThat(put("/api/bookings/" + bookingId + "/session-note", asCoach,
                "{\"noteText\":\"watch the knee\"}").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("A booking's health notes are for that booking's coach only")
    void bookingHealthNotesAreTheBookingCoachsOnly() {
        Long client = closedClientWithNote();
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        fixtures.affiliate(coach, gym);
        Long bookingId = book(client, coach);
        String path = "/api/bookings/" + bookingId + "/health-notes";

        assertThat(get(path, fixtures.tokenForCoach(fixtures.coach())).status()).isIn(403, 404);
        // The gym can see the booking (it settles the cash) — not the notes.
        assertThat(get("/api/bookings/" + bookingId, fixtures.tokenForGymManager(gym)).status()).isEqualTo(200);
        assertThat(get(path, fixtures.tokenForGymManager(gym)).status()).isIn(403, 404);
        // The client has their own endpoint for their own notes.
        assertThat(get(path, fixtures.tokenForClient(client)).status()).isIn(403, 404);
        assertThat(get(path, fixtures.tokenForClient(fixtures.client())).status()).isIn(403, 404);
    }
}
