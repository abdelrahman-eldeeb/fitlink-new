package com.example.fitlink.it.security;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SECURITY PROBES (audit 2026-09-18, Agent 2). Each test asserts the SECURE
 * behaviour; a FAILING test is evidence of a vulnerability. Every test prints a
 * "PROBE" line with the raw observations so the report can quote them.
 */
class ObjectBoundaryProbeIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;

    private static final BigDecimal PRICE = new BigDecimal("500.00");

    private Long userIdOfClient(Long clientProfileId) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, clientProfileId);
    }

    private Long userIdOfCoach(Long coachProfileId) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachProfileId);
    }

    private Long book(Long clientId, Long coachId, LocalTime at, String method, boolean useCredit) {
        Long slotId = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, at);
        BookingResponse b = inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                        null, null, null, null, useCredit, false, method)));
        return b.id();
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

    // ── SEC-003: client cancellation of a paid booking ───────────────────────

    @Test
    @DisplayName("PROBE SEC-003a: a card booking cancelled >2h ahead is refunded to the client")
    void earlyCardCancelRefunds() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        Long bookingId = book(clientId, coachId, LocalTime.of(10, 0), "VISA", false);
        BigDecimal escrowBefore = fixtures.platformBalance();

        var reply = patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(clientId), null);
        String payStatus = jdbc.queryForObject(
                "SELECT status || '/' || settlement_status FROM payments WHERE booking_id = ?", String.class, bookingId);

        System.out.println("PROBE SEC-003a cancel -> " + reply.status()
                + " | client credit " + fixtures.clientBalance(clientId)
                + " | escrow " + escrowBefore + " -> " + fixtures.platformBalance()
                + " | payment " + payStatus);
        assertThat(reply.status()).isEqualTo(200);
        assertThat(fixtures.clientBalance(clientId))
                .as("the 500 card payment should come back (as in-app credit)")
                .isEqualByComparingTo(PRICE);
    }

    @Test
    @DisplayName("PROBE SEC-003b: a credit booking cancelled <2h ahead costs the client 50%, not 150%")
    void lateCreditCancelChargesHalfOnly() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        fixtures.credit(clientId, PRICE);
        Long bookingId = book(clientId, coachId, LocalTime.of(10, 0), null, true);
        // move the session to start in one hour
        jdbc.update("UPDATE bookings SET scheduled_start = now() + interval '1 hour', "
                + "scheduled_end = now() + interval '2 hour' WHERE id = ?", bookingId);
        BigDecimal escrowBefore = fixtures.platformBalance();

        var reply = patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(clientId), null);

        System.out.println("PROBE SEC-003b late cancel -> " + reply.status()
                + " | client credit (started 500, paid 500) now " + fixtures.clientBalance(clientId)
                + " | coach " + fixtures.coachBalance(coachId)
                + " | escrow " + escrowBefore + " -> " + fixtures.platformBalance());
        assertThat(fixtures.clientBalance(clientId))
                .as("paid 500, fee 250 => 250 should come back")
                .isEqualByComparingTo(new BigDecimal("250.00"));
    }

    // ── SEC-004: dispute raised against a stranger's booking ─────────────────

    @Test
    @DisplayName("PROBE SEC-004: a client cannot raise disputes on other people's bookings (and so cannot auto-suspend a coach)")
    void strangerCannotDisputeOthersBookingsOrSuspendCoach() {
        Long coachId = fixtures.coach();
        Long attacker = fixtures.client();
        String attackerToken = fixtures.tokenForClient(attacker);
        Long attackerUserId = userIdOfClient(attacker);

        int created = 0;
        int firstStatus = -1;
        for (int i = 0; i < 5; i++) {
            var s = fixtures.paidSessionFor(coachId, PRICE, SettlementStatus.HELD, LocalTime.of(8 + i, 0));
            var reply = post("/api/disputes", attackerToken, null,
                    "{\"bookingId\":" + s.bookingId() + ",\"raisedByUserId\":" + attackerUserId
                            + ",\"reason\":\"probe\"}");
            if (i == 0) firstStatus = reply.status();
            if (reply.status() == 201) created++;
            System.out.println("PROBE SEC-004 dispute #" + (i + 1) + " -> " + reply.status() + " "
                    + (reply.body() == null ? "" : reply.body().substring(0, Math.min(300, reply.body().length()))));
        }
        String coachStatus = jdbc.queryForObject("SELECT status FROM users WHERE id = ?",
                String.class, userIdOfCoach(coachId));
        Integer reports = jdbc.queryForObject("SELECT report_count FROM users WHERE id = ?",
                Integer.class, userIdOfCoach(coachId));

        System.out.println("PROBE SEC-004 first dispute -> " + firstStatus + " | disputes created " + created
                + "/5 | coach report_count " + reports + " | coach status " + coachStatus);
        assertThat(created).as("disputes on bookings the attacker is not party to").isZero();
        assertThat(coachStatus).isEqualTo("ACTIVE");
    }

    // ── health notes ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("PROBE: health notes are unreadable by a stranger client, unrelated coach and unrelated gym")
    void healthNotesPrivate() {
        Long victim = fixtures.client();
        // Closed to coach inquiries: an approved coach may read the health
        // notes of a client who is open to them (owner, 2026-09-18), so the
        // relationship boundary is tested on a client who is not.
        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", victim);
        String victimToken = fixtures.tokenForClient(victim);
        var add = post("/api/clients/" + victim + "/health/notes", victimToken, null,
                "{\"noteType\":\"INJURY\",\"description\":\"knee ligament\"}");

        Long stranger = fixtures.client();
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        int asStranger = get("/api/clients/" + victim + "/health/notes", fixtures.tokenForClient(stranger)).status();
        int asCoach = get("/api/clients/" + victim + "/health/notes", fixtures.tokenForCoach(coach)).status();
        int asGym = get("/api/clients/" + victim + "/health/notes", fixtures.tokenForGymManager(gym)).status();
        int metricsAsCoach = get("/api/clients/" + victim + "/health/metrics", fixtures.tokenForCoach(coach)).status();
        int anon = get("/api/clients/" + victim + "/health/notes", null).status();
        int writeAsStranger = post("/api/clients/" + victim + "/health/notes", fixtures.tokenForClient(stranger), null,
                "{\"noteType\":\"INJURY\",\"description\":\"planted\"}").status();

        System.out.println("PROBE healthNotes add " + add.status() + " | stranger " + asStranger + " coach " + asCoach
                + " gym " + asGym + " metrics/coach " + metricsAsCoach + " anon " + anon
                + " write/stranger " + writeAsStranger);
        assertThat(add.status()).isEqualTo(201);
        assertThat(asStranger).isEqualTo(404);
        assertThat(asCoach).isEqualTo(404);
        assertThat(asGym).isEqualTo(404);
        assertThat(metricsAsCoach).isEqualTo(404);
        assertThat(anon).isEqualTo(401);
        assertThat(writeAsStranger).isEqualTo(404);
    }

    // FL-17, owner decision 2026-09-18: only a COMPLETED booking makes the coach
    // one of the client's providers. See CompletedBookingAccessIT for the rest.
    @Test
    @DisplayName("PROBE: a coach whose only booking with the client was CANCELLED cannot read their health notes")
    void cancelledBookingStillGrantsHealthAccess() {
        Long client = fixtures.client();
        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", client);
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach, LocalTime.of(9, 0), "CASH", false);
        patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null);
        post("/api/clients/" + client + "/health/notes", fixtures.tokenForClient(client), null,
                "{\"noteType\":\"MEDICAL\",\"description\":\"written after cancelling\"}");

        var read = get("/api/clients/" + client + "/health/notes", fixtures.tokenForCoach(coach));
        System.out.println("PROBE cancelledRelationship -> " + read.status() + " " + read.body());
        assertThat(read.status()).as("relationship ended before it began").isEqualTo(404);
    }

    // ── private session notes ────────────────────────────────────────────────

    @Test
    @DisplayName("PROBE: a private session note is readable by its coach only")
    void sessionNotePrivate() {
        var s = fixtures.paidSessionFor(fixtures.coach(), PRICE, SettlementStatus.HELD, LocalTime.of(10, 0));
        jdbc.update("UPDATE bookings SET status='COMPLETED', scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", s.bookingId());
        var save = put("/api/bookings/" + s.bookingId() + "/session-note",
                fixtures.tokenForCoach(s.coachProfileId()), "{\"noteText\":\"private observation\"}");

        Long otherCoach = fixtures.coach();
        int asOtherCoach = get("/api/bookings/" + s.bookingId() + "/session-note", fixtures.tokenForCoach(otherCoach)).status();
        int asClient = get("/api/bookings/" + s.bookingId() + "/session-note", fixtures.tokenForClient(s.clientProfileId())).status();
        int writeOther = put("/api/bookings/" + s.bookingId() + "/session-note",
                fixtures.tokenForCoach(otherCoach), "{\"noteText\":\"overwrite\"}").status();
        int asOwner = get("/api/bookings/" + s.bookingId() + "/session-note", fixtures.tokenForCoach(s.coachProfileId())).status();

        System.out.println("PROBE sessionNote save " + save.status() + " | otherCoach " + asOtherCoach
                + " client " + asClient + " write/otherCoach " + writeOther + " owner " + asOwner);
        assertThat(asOtherCoach).isEqualTo(404);
        assertThat(asClient).isIn(403, 404);
        assertThat(writeOther).isIn(403, 404);
    }

    // ── credit redemption, QR passes, payouts, cash confirm ──────────────────

    @Test
    @DisplayName("PROBE: nobody can redeem (cash out) another party's credit")
    void creditRedeemPinned() {
        Long clientA = fixtures.client();
        Long clientB = fixtures.client();
        fixtures.credit(clientB, PRICE);
        Long coachA = fixtures.coach();
        Long coachB = fixtures.coach();
        Long gymA = fixtures.gym();
        Long gymB = fixtures.gym();

        int c = post("/api/clients/" + clientB + "/penalty/redeem", fixtures.tokenForClient(clientA), null, "{}").status();
        int k = post("/api/coaches/" + coachB + "/penalty/redeem", fixtures.tokenForCoach(coachA), null, "{}").status();
        int g = post("/api/gyms/" + gymB + "/penalty/redeem", fixtures.tokenForGymManager(gymA), null, "{}").status();
        int coachOnClient = post("/api/clients/" + clientB + "/penalty/redeem", fixtures.tokenForCoach(coachA), null, "{}").status();

        System.out.println("PROBE redeem client->client " + c + " coach->coach " + k + " gym->gym " + g
                + " coach->client " + coachOnClient + " | clientB balance " + fixtures.clientBalance(clientB));
        assertThat(c).isEqualTo(404);
        assertThat(k).isEqualTo(404);
        assertThat(g).isEqualTo(404);
        assertThat(coachOnClient).isIn(403, 404);
        assertThat(fixtures.clientBalance(clientB)).isEqualByComparingTo(PRICE);
    }

    @Test
    @DisplayName("PROBE: another user's QR passes and admin payout queue are unreachable")
    void passesAndPayoutsPinned() {
        Long victim = fixtures.client();
        Long attacker = fixtures.client();
        Long coach = fixtures.coach();
        int qr = get("/api/users/" + userIdOfClient(victim) + "/qr", fixtures.tokenForClient(attacker)).status();
        int payoutsAsCoach = get("/api/admin/payouts", fixtures.tokenForCoach(coach)).status();
        int payoutsAnon = get("/api/admin/payouts", null).status();
        var s = fixtures.paidSessionFor(coach, PRICE, SettlementStatus.HELD, LocalTime.of(11, 0));
        int sendAsCoach = post("/api/admin/payouts/payments/" + s.paymentId() + "/send",
                fixtures.tokenForCoach(coach), null, "{}").status();
        int disputesOpen = get("/api/disputes/open", fixtures.tokenForClient(attacker)).status();

        System.out.println("PROBE qr/other " + qr + " payouts/coach " + payoutsAsCoach + " payouts/anon " + payoutsAnon
                + " send/coach " + sendAsCoach + " disputes/open client " + disputesOpen);
        assertThat(qr).isEqualTo(404);
        assertThat(payoutsAsCoach).isEqualTo(403);
        assertThat(payoutsAnon).isEqualTo(401);
        assertThat(sendAsCoach).isEqualTo(403);
        assertThat(disputesOpen).isEqualTo(403);
    }

    @Test
    @DisplayName("PROBE: cash can be confirmed only by the booking's own coach (or its gym)")
    void cashConfirmPinned() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach, LocalTime.of(12, 0), "CASH", false);
        Long otherCoach = fixtures.coach();
        Long otherGym = fixtures.gym();

        int asOtherCoach = patch("/api/bookings/" + bookingId + "/payment/confirm", fixtures.tokenForCoach(otherCoach), null).status();
        int asOtherGym = patch("/api/bookings/" + bookingId + "/payment/confirm", fixtures.tokenForGymManager(otherGym), null).status();
        int asClient = patch("/api/bookings/" + bookingId + "/payment/confirm", fixtures.tokenForClient(client), null).status();
        int rejectOther = patch("/api/bookings/" + bookingId + "/payment/reject", fixtures.tokenForCoach(otherCoach), null).status();

        System.out.println("PROBE cashConfirm otherCoach " + asOtherCoach + " otherGym " + asOtherGym
                + " client " + asClient + " reject/otherCoach " + rejectOther);
        assertThat(asOtherCoach).isEqualTo(404);
        assertThat(asOtherGym).isEqualTo(404);
        assertThat(asClient).isEqualTo(403);
        assertThat(rejectOther).isEqualTo(404);
    }

    // ── approval bypass ──────────────────────────────────────────────────────

    @Test
    @DisplayName("PROBE SEC-005: an unapproved (PENDING) coach cannot publish slots or be booked")
    void pendingCoachCannotSell() {
        Long coach = fixtures.coach(); // priced fixture coach
        jdbc.update("UPDATE coach_profiles SET approval_status = 'PENDING' WHERE id = ?", coach);
        String date = LocalDate.now().plusDays(10).toString();
        var slot = post("/api/coaches/" + coach + "/availability", fixtures.tokenForCoach(coach), null,
                "{\"slotDate\":\"" + date + "\",\"startTime\":\"10:00\",\"endTime\":\"11:00\",\"deliveryMode\":\"IN_PERSON\"}");
        Long client = fixtures.client();
        Long fixtureSlot = fixtures.slot(coach, 1);
        Attempt<Long> booked;
        try {
            booked = new Attempt<>(inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                    client, fixtureSlot, "IN_PERSON", null, null, null, null, false, false, "CASH")).id()), null);
        } catch (Throwable t) {
            booked = new Attempt<>(null, t);
        }

        System.out.println("PROBE SEC-005 pending coach slot -> " + slot.status() + " " + slot.body()
                + " | client booking of pending coach -> " + (booked.succeeded() ? "CREATED " + booked.value()
                        : "refused " + booked.error().getMessage()));
        assertThat(slot.status()).as("slot publication by a PENDING coach").isNotEqualTo(201);
        assertThat(booked.succeeded()).as("booking a PENDING coach").isFalse();
    }

    // ── suspension ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("PROBE: a suspended account's live token loses the app immediately")
    void suspendedTokenDies() {
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        String app = "/api/users/" + userIdOfClient(client) + "/client-profile";
        int before = get(app, token).status();
        jdbc.update("UPDATE users SET status='SUSPENDED' WHERE id = ?", userIdOfClient(client));
        int after = get(app, token).status();
        // Since 2026-09-20 the token still answers "who am I" and the appeal
        // calls — that is the whole of a suspended client's session
        // (SuspensionAppealIT). Everything the app does is gone at once.
        int me = get("/api/auth/me", token).status();
        System.out.println("PROBE suspended profile before " + before + " after " + after + " | me " + me);
        assertThat(before).isEqualTo(200);
        assertThat(after).isEqualTo(403);
        assertThat(me).isEqualTo(200);
    }

    // ── client directory privacy ─────────────────────────────────────────────

    @Test
    @DisplayName("PROBE SEC-006: the coach-facing client directory hides clients who blocked introductions and never returns phone/DOB")
    void clientDirectoryPrivacy() {
        Long client = fixtures.client();
        jdbc.update("UPDATE users SET phone_number = '01000000000', date_of_birth = '1990-01-01' WHERE id = ?",
                userIdOfClient(client));
        jdbc.update("UPDATE client_profiles SET block_coach_inquiries = true WHERE id = ?", client);
        Long coach = fixtures.coach();

        var dir = get("/api/clients/search", fixtures.tokenForCoach(coach));
        var detail = get("/api/clients/" + client, fixtures.tokenForCoach(coach));
        System.out.println("PROBE SEC-006 directory " + dir.status() + " " + dir.body()
                + " | detail/unrelated coach " + detail.status());
        assertThat(dir.body()).as("a client who blocked introductions is listed").doesNotContain("\"id\":" + client + ",");
        assertThat(dir.body()).as("phone number leaked to an unrelated coach").doesNotContain("01000000000");
    }

    // ── class price validation ───────────────────────────────────────────────

    @Test
    @DisplayName("PROBE: a gym cannot create a class with a negative price")
    void negativeClassPrice() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        String date = LocalDate.now().plusDays(10).toString();
        var reply = post("/api/gyms/" + gym + "/classes", fixtures.tokenForGymManager(gym), null,
                "{\"className\":\"neg\",\"classDate\":\"" + date + "\",\"startTime\":\"10:00\",\"endTime\":\"11:00\","
                        + "\"totalSlots\":5,\"coachProfileId\":" + coach + ",\"priceEgp\":-100}");
        var foreignCoach = post("/api/gyms/" + gym + "/classes", fixtures.tokenForGymManager(gym), null,
                "{\"className\":\"poach\",\"classDate\":\"" + date + "\",\"startTime\":\"12:00\",\"endTime\":\"13:00\","
                        + "\"totalSlots\":5,\"coachProfileId\":" + fixtures.coach() + ",\"priceEgp\":100}");
        System.out.println("PROBE negativeClassPrice -> " + reply.status() + " " + reply.body()
                + " | class with a non-affiliated coach -> " + foreignCoach.status());
        assertThat(reply.status()).isEqualTo(400);
    }
}
