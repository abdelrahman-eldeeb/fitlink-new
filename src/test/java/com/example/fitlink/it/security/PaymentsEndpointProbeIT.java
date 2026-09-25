package com.example.fitlink.it.security;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FL-01 (audit 2026-09-18). {@code POST /api/payments} used to record a
 * COMPLETED payment for any booking named in the body and credit the coach at
 * once — a client, or a stranger, could settle a cash booking with money nobody
 * paid, and the coach could cash it out. The endpoint is gone; these tests keep
 * it gone for every role, and check that no balance moves.
 */
class PaymentsEndpointProbeIT extends IntegrationTestBase {

    @Autowired private BookingService bookingService;

    private Long cardBooking(Long clientId, Long coachId) {
        Long slotId = fixtures.slot(coachId, 1);
        BookingResponse b = inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                        null, null, null, null, false, false, "VISA")));
        return b.id();
    }

    private Integer paymentRows(Long bookingId) {
        return jdbc.queryForObject("SELECT count(*) FROM payments WHERE booking_id = ?", Integer.class, bookingId);
    }

    @Test
    @DisplayName("No role can settle a booking through POST /api/payments")
    void noRoleCanPostAPayment() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        Long gymId = fixtures.gym();
        Long bookingId = cardBooking(clientId, coachId);
        String body = "{\"bookingId\":" + bookingId + ",\"paymobTransactionId\":\"anything\"}";

        int asClient = post("/api/payments", fixtures.tokenForClient(clientId), null, body).status();
        int asStranger = post("/api/payments", fixtures.tokenForClient(fixtures.client()), null, body).status();
        int asCoach = post("/api/payments", fixtures.tokenForCoach(coachId), null, body).status();
        int asGym = post("/api/payments", fixtures.tokenForGymManager(gymId), null, body).status();

        assertThat(java.util.List.of(asClient, asStranger, asCoach, asGym))
                .allSatisfy(s -> assertThat(s).isIn(403, 404, 405));
        assertThat(paymentRows(bookingId)).as("only the card payment the booking made").isEqualTo(1);
    }

    @Test
    @DisplayName("A client cannot mint coach credit by 'paying' their own booking a second time")
    void ownBookingCannotBeMarkedPaidAgain() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        Long bookingId = cardBooking(clientId, coachId);
        BigDecimal coachBefore = fixtures.coachBalance(coachId);

        post("/api/payments", fixtures.tokenForClient(clientId), null,
                "{\"bookingId\":" + bookingId + ",\"paymobTransactionId\":\"anything-at-all\"}");

        assertThat(fixtures.coachBalance(coachId))
                .as("coach balance must not grow from a payment nobody made")
                .isEqualByComparingTo(coachBefore);
        assertThat(paymentRows(bookingId)).isEqualTo(1);
    }
}
