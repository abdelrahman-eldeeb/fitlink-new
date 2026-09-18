package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.service.CashPaymentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-18 (round 2, decision C): a client who owes FitLink money
 * can do nothing that books or buys until it is paid off.
 *
 * <p>What counts as owing: a negative client credit balance. Only a penalty
 * charge makes one — cash that was never handed over (the coach or gym marked
 * it unpaid, charged in full), or a cash booking or class place cancelled
 * inside two hours (half its price). Money already paid by card or credit is
 * refunded rather than charged, so it never creates debt. The balance comes
 * back to zero by paying it off on My Credit, by admin approving the client's
 * appeal against the charge (the excuse route), or by credit landing on top
 * of it.
 *
 * <p>Every entry point is checked over HTTP, and each refusal is the same
 * machine-readable {@code OUTSTANDING_DEBT} so the app can show one translated
 * explanation. Reads and paying the debt itself stay open.
 */
class OutstandingDebtIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;
    @Autowired private CashPaymentService cashPaymentService;

    private Long book(Long clientId, Long slotId, String method) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                clientId, slotId, "IN_PERSON", null, null, null, null, false, false, method))).id();
    }

    /** A cash session cancelled inside two hours: the client owes half of 500. */
    private void lateCashCancel(Long clientId) {
        Long coach = fixtures.coach();
        Long bookingId = book(clientId, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(15, 0)), "CASH");
        jdbc.update("UPDATE bookings SET scheduled_start = now() + interval '1 hour', "
                + "scheduled_end = now() + interval '2 hour' WHERE id = ?", bookingId);
        assertThat(patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(clientId), null).status())
                .isEqualTo(200);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo("-250.00");
    }

    private HttpReply getAs(String token, String path) {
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

    private static void assertDebtRefusal(HttpReply reply) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(409);
        assertThat(reply.body()).contains("\"error\":\"OUTSTANDING_DEBT\"").contains("250.00");
    }

    private String bookingBody(Long clientId, Long slotId) {
        return "{\"clientProfileId\":" + clientId + ",\"availabilitySlotId\":" + slotId
                + ",\"sessionType\":\"IN_PERSON\",\"paymentMethod\":\"VISA\"}";
    }

    @Test
    @DisplayName("debt blocks every booking and purchase entry point; reads work; paying it off unblocks")
    void debtBlocksEveryEntryPointUntilPaid() {
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);

        // Things the client holds from before the debt.
        Long coach = fixtures.coach();
        Long heldBooking = book(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(8, 0)), "VISA");
        Long otherSlotSameCoach = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(18, 0));

        // Things on sale.
        Long freeSlot = fixtures.slot(fixtures.coach(), 1);
        Long fullSlot = fixtures.slot(fixtures.coach(), 1);
        book(fixtures.client(), fullSlot, "VISA");
        Long gym = fixtures.gym();
        Long openClass = fixtures.classSchedule(gym, 5);
        Long fullClass = fixtures.classSchedule(gym, 1);
        jdbc.update("UPDATE class_schedules SET available_slots = 0 WHERE id = ?", fullClass);
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        Long pkg = fixtures.coachPackage(fixtures.coach(), new BigDecimal("900.00"));
        Long perk = fixtures.loyaltyPerk(10, null);
        fixtures.points(client, 100);
        String promo = fixtures.promoCode(new BigDecimal("20.00"), false, null);

        lateCashCancel(client);

        assertDebtRefusal(post("/api/bookings", token, null, bookingBody(client, freeSlot)));
        assertDebtRefusal(post("/api/classes/" + openClass + "/registrations", token, null,
                "{\"clientProfileId\":" + client + ",\"paymentMethod\":\"VISA\"}"));
        assertDebtRefusal(post("/api/client-packages/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + pkg + ",\"paymentMethod\":\"VISA\"}"));
        assertDebtRefusal(post("/api/client-memberships/purchase", token, null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}"));
        assertDebtRefusal(post("/api/waitlist/slots/" + fullSlot + "?clientProfileId=" + client, token, null, "{}"));
        assertDebtRefusal(post("/api/waitlist/classes/" + fullClass + "?clientProfileId=" + client, token, null, "{}"));
        assertDebtRefusal(post("/api/loyalty-perks/" + perk + "/redeem", token, null, "{}"));
        assertDebtRefusal(post("/api/bookings/" + heldBooking + "/reschedule-requests", token, null,
                "{\"proposedSlotId\":" + otherSlotSameCoach + "}"));

        var promoCheck = post("/api/promo-codes/validate", token, null,
                "{\"code\":\"" + promo + "\",\"amount\":300,\"clientProfileId\":" + client + "}");
        assertThat(promoCheck.status()).isEqualTo(200);
        assertThat(promoCheck.body()).contains("\"valid\":false").contains("\"reason\":\"OUTSTANDING_DEBT\"");

        assertThat(fixtures.loyaltyPoints(client)).as("no perk was bought").isEqualTo(100);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM client_packages WHERE client_profile_id = ?",
                Integer.class, client)).isZero();

        // Reads still work.
        assertThat(getAs(token, "/api/bookings/client/" + client).status()).isEqualTo(200);
        assertThat(getAs(token, "/api/clients/" + client + "/penalty/charges").status()).isEqualTo(200);

        // Paying it off clears the block at once.
        var pay = post("/api/clients/" + client + "/penalty/pay", token, null,
                "{\"paymentMethod\":\"VISA\",\"paymobTransactionId\":\"it-debt-1\"}");
        assertThat(pay.status()).as(pay.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(BigDecimal.ZERO);

        var booked = post("/api/bookings", token, null, bookingBody(client, freeSlot));
        assertThat(booked.status()).as(booked.body()).isEqualTo(201);
        assertThat(post("/api/loyalty-perks/" + perk + "/redeem", token, null, "{}").status()).isEqualTo(201);
    }

    @Test
    @DisplayName("cash never handed over: charged in full, blocked, and an approved appeal (the excuse) unblocks")
    void unpaidCashBlocksUntilTheAppealIsApproved() {
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        Long coach = fixtures.coach();
        Long bookingId = book(client, fixtures.slot(coach, 1), "CASH");
        // The session happened and ended ten minutes ago: inside the window to mark it unpaid.
        jdbc.update("UPDATE bookings SET scheduled_start = now() - interval '70 minute', "
                + "scheduled_end = now() - interval '10 minute' WHERE id = ?", bookingId);
        inTransaction(() -> cashPaymentService.rejectSession(bookingId));
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo("-500.00");
        Long freeSlot = fixtures.slot(fixtures.coach(), 1);

        var refused = post("/api/bookings", token, null, bookingBody(client, freeSlot));
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).contains("OUTSTANDING_DEBT").contains("500.00");

        Long chargeId = jdbc.queryForObject("SELECT id FROM penalty_charges WHERE client_profile_id = ?",
                Long.class, client);
        Long userId = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
        var appeal = post("/api/penalty-charges/" + chargeId + "/appeals", token, null,
                "{\"userId\":" + userId + ",\"reason\":\"I paid the coach in person\"}");
        assertThat(appeal.status()).as(appeal.body()).isEqualTo(201);
        assertThat(post("/api/bookings", token, null, bookingBody(client, freeSlot)).status())
                .as("a pending appeal does not lift the block").isEqualTo(409);
        Long appealId = jdbc.queryForObject("SELECT id FROM penalty_appeals WHERE penalty_charge_id = ?",
                Long.class, chargeId);

        var approved = patch("/api/admin/penalty-appeals/" + appealId + "/respond", fixtures.adminToken(),
                "{\"decision\":\"APPROVED\",\"adminNotes\":\"IT\"}");
        assertThat(approved.status()).as(approved.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(BigDecimal.ZERO);

        var booked = post("/api/bookings", token, null, bookingBody(client, freeSlot));
        assertThat(booked.status()).as(booked.body()).isEqualTo(201);
    }
}
