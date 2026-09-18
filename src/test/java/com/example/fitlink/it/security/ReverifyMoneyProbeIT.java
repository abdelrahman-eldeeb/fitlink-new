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
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RE-VERIFICATION PROBES (Agent 2, 2026-09-18) of the late-cancellation / payout
 * remediation. Each asserts the SECURE behaviour, chiefly money conservation:
 * client credit + coach credit + escrow must equal what the client paid.
 * A failing test is evidence.
 */
class ReverifyMoneyProbeIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;

    private static final BigDecimal PRICE = new BigDecimal("500.00");

    private Long book(Long client, Long coach, LocalTime at, String method, boolean credit, String promo) {
        Long slotId = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, at);
        BookingResponse b = inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slotId, "IN_PERSON", null, null, null, promo, credit, false, method)));
        return b.id();
    }

    private void startsInOneHour(Long bookingId) {
        jdbc.update("UPDATE bookings SET scheduled_start = now() + interval '1 hour', "
                + "scheduled_end = now() + interval '2 hour' WHERE id = ?", bookingId);
    }

    private Long paymentId(Long bookingId) {
        return jdbc.queryForObject("SELECT id FROM payments WHERE booking_id = ?", Long.class, bookingId);
    }

    private String payment(Long bookingId) {
        return jdbc.queryForObject("SELECT status || '/' || settlement_status || ' coach=' || coalesce(coach_payout_amount,0) "
                + "FROM payments WHERE booking_id = ?", String.class, bookingId);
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

    @Test
    @DisplayName("PROBE R1: late cancel (credit) then admin sends the kept half once — conserved, second send refused")
    void lateCancelThenSendTwice() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        fixtures.credit(client, PRICE);
        Long bookingId = book(client, coach, LocalTime.of(10, 0), null, true, null);
        startsInOneHour(bookingId);
        var cancel = patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null);
        String admin = fixtures.adminToken();
        var send1 = post("/api/admin/payouts/payments/" + paymentId(bookingId) + "/send", admin, null, "{}");
        var send2 = post("/api/admin/payouts/payments/" + paymentId(bookingId) + "/send", admin, null, "{}");
        BigDecimal total = fixtures.clientBalance(client).add(fixtures.coachBalance(coach)).add(fixtures.platformBalance());
        System.out.println("PROBE R1 cancel " + cancel.status() + " send1 " + send1.status() + " send2 " + send2.status()
                + " | client " + fixtures.clientBalance(client) + " coach " + fixtures.coachBalance(coach)
                + " escrow " + fixtures.platformBalance() + " | payment " + payment(bookingId) + " | total " + total);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("250.00");
        assertThat(send1.status()).isEqualTo(200);
        assertThat(send2.status()).isEqualTo(409);
        assertThat(total).isEqualByComparingTo(PRICE);
    }

    @Test
    @DisplayName("PROBE R2: late cancel of a promo-discounted card booking refunds half of what was actually paid")
    void lateCancelPromo() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        String code = fixtures.promoCode(new BigDecimal("100.00"), true, null);
        Long bookingId = book(client, coach, LocalTime.of(11, 0), "VISA", false, code);
        BigDecimal escrowPaid = fixtures.platformBalance();
        startsInOneHour(bookingId);
        patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null);
        var send = post("/api/admin/payouts/payments/" + paymentId(bookingId) + "/send", fixtures.adminToken(), null, "{}");
        BigDecimal total = fixtures.clientBalance(client).add(fixtures.coachBalance(coach)).add(fixtures.platformBalance());
        System.out.println("PROBE R2 paid(escrow) " + escrowPaid + " | client " + fixtures.clientBalance(client)
                + " coach " + fixtures.coachBalance(coach) + " escrow " + fixtures.platformBalance()
                + " send " + send.status() + " | total " + total
                + " | promo redemptions " + fixtures.promoRedemptionCount(code));
        assertThat(escrowPaid).isEqualByComparingTo("400.00");
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("200.00");
        assertThat(total).isEqualByComparingTo("400.00");
    }

    @Test
    @DisplayName("PROBE R3: cancelling a booking whose money admin already RELEASED claws it back from the coach, conserved")
    void cancelAfterRelease() {
        var s = fixtures.paidSession(PRICE, SettlementStatus.RELEASED); // coach already holds 500
        startsInOneHour(s.bookingId());
        var cancel = patch("/api/bookings/" + s.bookingId() + "/cancel", fixtures.tokenForClient(s.clientProfileId()), null);
        var send = post("/api/admin/payouts/payments/" + s.paymentId() + "/send", fixtures.adminToken(), null, "{}");
        BigDecimal total = fixtures.clientBalance(s.clientProfileId()).add(fixtures.coachBalance(s.coachProfileId()))
                .add(fixtures.platformBalance());
        System.out.println("PROBE R3 cancel " + cancel.status() + " send " + send.status()
                + " | client " + fixtures.clientBalance(s.clientProfileId()) + " coach " + fixtures.coachBalance(s.coachProfileId())
                + " escrow " + fixtures.platformBalance() + " | payment " + payment(s.bookingId()) + " | total " + total);
        assertThat(total).isEqualByComparingTo(PRICE);
        assertThat(send.status()).isEqualTo(409);
    }

    @Test
    @DisplayName("PROBE R4: coach suspended with a future paid booking — the cascade refund and an admin 'late-cancellation' send cannot both pay out")
    void suspensionCascadeThenSend() {
        var s = fixtures.paidSession(PRICE, SettlementStatus.HELD); // escrow 500, booking in 30 days
        String admin = fixtures.adminToken();
        var suspend = patch("/api/admin/users/" + s.coachUserId() + "/suspend", admin, "{\"reason\":\"probe\"}");
        String afterSuspend = payment(s.bookingId());
        BigDecimal clientAfterCascade = fixtures.clientBalance(s.clientProfileId());
        BigDecimal escrowAfterCascade = fixtures.platformBalance();
        var queue = get("/api/admin/payouts", admin);
        var send = post("/api/admin/payouts/payments/" + s.paymentId() + "/send", admin, null, "{}");
        BigDecimal client = fixtures.clientBalance(s.clientProfileId());
        BigDecimal coach = fixtures.coachBalance(s.coachProfileId());
        BigDecimal total = client.add(coach).add(fixtures.platformBalance());
        System.out.println("PROBE R4 suspend " + suspend.status() + " | after cascade: payment " + afterSuspend
                + ", client " + clientAfterCascade + ", escrow " + escrowAfterCascade
                + " | queue shows LATE_CANCELLATION: " + queue.body().contains("LATE_CANCELLATION")
                + " | send " + send.status() + " | client " + client + " coach " + coach
                + " escrow " + fixtures.platformBalance() + " | total " + total + " (client paid 500)");
        assertThat(total).as("money in the ledger after cascade + send").isEqualByComparingTo(PRICE);
        assertThat(send.status()).as("a suspension cancel is not a late cancellation").isNotEqualTo(200);
    }

    @Test
    @DisplayName("PROBE R5: a late-cancelled booking cannot then be disputed for the rest")
    void lateCancelThenDispute() {
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        fixtures.credit(client, PRICE);
        Long bookingId = book(client, coach, LocalTime.of(12, 0), null, true, null);
        startsInOneHour(bookingId);
        patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null);
        jdbc.update("UPDATE bookings SET scheduled_start = now() - interval '2 hour', "
                + "scheduled_end = now() - interval '1 hour' WHERE id = ?", bookingId);
        var dispute = post("/api/disputes", fixtures.tokenForClient(client), null,
                "{\"bookingId\":" + bookingId + ",\"reason\":\"probe\"}");
        System.out.println("PROBE R5 dispute on cancelled booking -> " + dispute.status() + " " + dispute.body());
        assertThat(dispute.status()).isNotEqualTo(201);
    }
}
