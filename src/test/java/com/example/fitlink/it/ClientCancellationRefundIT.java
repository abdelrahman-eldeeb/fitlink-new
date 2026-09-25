package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FL-03 / FL-04 (audit 2026-09-18) and the owner's rule of the same day: a
 * client who cancels something they already paid for gets all of it back as
 * credit more than two hours ahead, and half inside two hours. The kept half
 * stays held and admin sends it to the coach or gym without a scan. Before
 * this, a cancelled card session refunded nothing (late: +50% on top), and a
 * cancelled class place took the money back off the gym and credited nobody.
 *
 * <p>Every test also checks the money adds up: whatever left the client is in
 * escrow or in a provider's balance, never nowhere.
 */
class ClientCancellationRefundIT extends IntegrationTestBase {

    private static final BigDecimal SESSION = new BigDecimal("500.00");
    private static final BigDecimal CLASS = new BigDecimal("100.00");

    @Autowired private BookingService bookingService;
    @Autowired private ClassRegistrationService classRegistrationService;

    private Long bookSession(Long clientId, Long coachId, String method, boolean useCredit) {
        Long slotId = fixtures.slot(coachId, 1);
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                clientId, slotId, "IN_PERSON", null, null, null, null, useCredit, false, method))).id();
    }

    private void startsInAnHour(Long bookingId) {
        jdbc.update("UPDATE bookings SET scheduled_start = now() + interval '1 hour', "
                + "scheduled_end = now() + interval '2 hour' WHERE id = ?", bookingId);
    }

    private int cancelSession(Long bookingId, Long clientId) {
        return patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(clientId), null).status();
    }

    private String payment(String column, Long id) {
        return jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments WHERE "
                + column + " = ?", String.class, id);
    }

    private Long paymentId(String column, Long id) {
        return jdbc.queryForObject("SELECT id FROM payments WHERE " + column + " = ?", Long.class, id);
    }

    private int penaltyCharges(Long clientId) {
        return jdbc.queryForObject("SELECT count(*) FROM penalty_charges WHERE client_profile_id = ?", Integer.class, clientId);
    }

    // ── sessions ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Card session cancelled more than 2h ahead: everything back as credit, escrow back where it was")
    void earlyCardSessionCancelRefundsAll() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long bookingId = bookSession(client, coach, "VISA", false);

        assertThat(cancelSession(bookingId, client)).isEqualTo(200);

        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(SESSION);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);
        assertThat(payment("booking_id", bookingId)).startsWith("REFUNDED");
        assertThat(penaltyCharges(client)).isZero();
    }

    @Test
    @DisplayName("Card session cancelled inside 2h: half back, half held, admin sends it without a scan")
    void lateCardSessionCancelKeepsHalfForAdminToSend() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        BigDecimal escrowBefore = fixtures.platformBalance();
        BigDecimal coachBefore = fixtures.coachBalance(coach);
        Long bookingId = bookSession(client, coach, "VISA", false);
        startsInAnHour(bookingId);

        assertThat(cancelSession(bookingId, client)).isEqualTo(200);

        BigDecimal half = new BigDecimal("250.00");
        assertThat(fixtures.clientBalance(client)).as("half back, and no fee on top").isEqualByComparingTo(half);
        assertThat(penaltyCharges(client)).isZero();
        assertThat(payment("booking_id", bookingId)).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore.add(half));

        var queue = get("/api/admin/payouts", fixtures.adminToken());
        Long paymentId = paymentId("booking_id", bookingId);
        assertThat(queue.body()).contains("\"id\":" + paymentId).contains("LATE_CANCELLATION");

        var send = post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.adminToken(), null, "{}");
        assertThat(send.status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(coachBefore.add(half));
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);

        var again = post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.adminToken(), null, "{}");
        assertThat(again.status()).as("sent once only").isEqualTo(409);
        assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(coachBefore.add(half));
    }

    @Test
    @DisplayName("Token session cancelled inside 2h: 5 Tokens paid 500; FitLink keeps 3 (worth 300, covering the 250 kept), 2 come back as Tokens")
    void lateTokenSessionCancelReturnsTokens() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        fixtures.tokens(client, 5);
        Long bookingId = bookSession(client, coach, "TOKENS", false);
        assertThat(fixtures.tokenBalance(client)).isZero();
        startsInAnHour(bookingId);

        assertThat(cancelSession(bookingId, client)).isEqualTo(200);

        assertThat(fixtures.tokenBalance(client)).isEqualTo(2);
        assertThat(fixtures.clientBalance(client)).as("never into EGP My Credit").isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(penaltyCharges(client)).isZero();
    }

    @Test
    @DisplayName("Cash and My Credit are refused at checkout (phase_bu): nothing is booked")
    void cashAndCreditAreRefused() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        fixtures.credit(client, SESSION);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> bookSession(client, coach, "CASH", false))
                .isInstanceOf(com.example.fitlink.common.exception.BadRequestException.class)
                .hasMessageContaining("Cash is no longer accepted");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> bookSession(client, coach, null, true))
                .isInstanceOf(com.example.fitlink.common.exception.BadRequestException.class)
                .hasMessageContaining("My Credit can no longer be used");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE client_profile_id = ?",
                Integer.class, client)).isZero();
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(SESSION);
    }

    // ── class places ──────────────────────────────────────────────────────

    private Long cardClassPlace(Long clientId, Long classId) {
        inTransaction(() -> classRegistrationService.register(classId, clientId, null, "VISA", null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? AND client_profile_id = ?",
                Long.class, classId, clientId);
    }

    @Test
    @DisplayName("Card class place cancelled more than 2h ahead: the client gets it all back (it used to vanish)")
    void earlyCardClassCancelRefundsAll() {
        Long client = fixtures.client();
        Long classId = fixtures.classSchedule(fixtures.gym(), 5);
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long registrationId = cardClassPlace(client, classId);

        inTransaction(() -> classRegistrationService.cancel(classId, client));

        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(CLASS);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);
        assertThat(payment("class_registration_id", registrationId)).startsWith("REFUNDED");
    }

    @Test
    @DisplayName("Card class place cancelled inside 2h: half back, half held for the gym, sendable without a scan")
    void lateCardClassCancelKeepsHalfForTheGym() {
        Long client = fixtures.client();
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long registrationId = cardClassPlace(client, classId);
        jdbc.update("UPDATE class_schedules SET class_date = (now() + interval '1 hour')::date, "
                + "start_time = (now() + interval '1 hour')::time, "
                // Ends by midnight: run after 22:00, an hour-long class would end
                // "before" it starts and break chk_class_schedules_time.
                + "end_time = CASE WHEN (now() + interval '2 hour')::date > (now() + interval '1 hour')::date "
                + "THEN time '23:59:59' ELSE (now() + interval '2 hour')::time END WHERE id = ?", classId);

        inTransaction(() -> classRegistrationService.cancel(classId, client));

        BigDecimal half = new BigDecimal("50.00");
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(half);
        assertThat(penaltyCharges(client)).isZero();
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore.add(half));

        Long paymentId = paymentId("class_registration_id", registrationId);
        var send = post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.adminToken(), null, "{}");
        assertThat(send.status()).isEqualTo(200);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);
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
}
