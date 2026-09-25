package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The price of a booking belongs to the server, and the client's credit can
 * only be spent once.
 *
 * <p>Two defects from the 2026-09-02 audit (HANDOFF §0.2a 1 and 3), which share
 * a method and nothing else.
 *
 * <h2>1. The price used to arrive in the request body</h2>
 * {@code CreateBookingRequest.price} was written straight onto the booking, and
 * {@code booking.price} is what {@code recordSessionPayment} splits between the
 * coach and the gym and what is taken out of My Credit. Nothing compared it to
 * anything. A client posting {@code {"price": 1}} bought a 500 EGP session for
 * one, and a negative price paid them. Every sibling purchase path — package,
 * membership, class — already read the price off the server-side entity; this
 * was the one that did not. It now resolves through
 * {@code SessionPricingResolver} from the slot's own coach and delivery mode,
 * and the request field is an estimate that is checked, never charged.
 *
 * <h2>2. Credit could be spent twice</h2>
 * The client was loaded with {@code findById}, the balance checked, and the
 * balance decremented — with the only lock in the method held on the
 * <em>slot</em>. Two bookings of two <em>different</em> slots take two
 * different slot locks, so nothing serialised them: both read 100, both passed
 * "you have enough", both spent it. The client got two sessions for one
 * session's money and finished on a balance of zero rather than minus one
 * hundred.
 *
 * <p><b>Verified able to fail.</b> For the price tests, use
 * {@code request.price()} again for {@code booking.price} in
 * {@code BookingServiceImpl} and {@code underpricedBookingIsRefused} lets the
 * 1 EGP through. For the race, put {@code findById} back in place of
 * {@code findByIdForUpdate} at the top of {@code createBooking} and
 * {@code creditCannotBeSpentTwice} books twice on one balance. Both were done
 * once; a test that cannot fail is worth nothing.
 */
class BookingPriceIT extends IntegrationTestBase {

    private static final BigDecimal LIST_PRICE = new BigDecimal("500.00");

    @Autowired private BookingService bookingService;

    @Test
    @DisplayName("a booking posted with a price the client invented is refused")
    void underpricedBookingIsRefused() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        fixtures.priceSessions(coachId, LIST_PRICE);
        Long slotId = fixtures.slot(coachId, 1);

        assertThatThrownBy(() -> inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                        new BigDecimal("1.00"), null, null, null, false, false, "VISA"))))
                .as("the 1 EGP is rejected rather than charged")
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("price of this session has changed");

        assertThat(bookingsFor(clientId))
                .as("nothing was created")
                .isZero();
    }

    /**
     * The non-adversarial half of the same bug, and the reason it would have
     * shipped: the frontend sends {@code price: price ?? 0} and so books at
     * zero whenever its own price lookup fails. That used to be a free session
     * with the coach paid nothing.
     */
    @Test
    @DisplayName("a booking posted at zero because the UI's lookup failed is refused too")
    void zeroPricedBookingIsRefused() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        fixtures.priceSessions(coachId, LIST_PRICE);
        Long slotId = fixtures.slot(coachId, 1);

        assertThatThrownBy(() -> inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                        BigDecimal.ZERO, null, null, null, false, false, "VISA"))))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("with no price in the request at all, the server charges its own")
    void serverPriceIsCharged() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        fixtures.priceSessions(coachId, LIST_PRICE);
        Long slotId = fixtures.slot(coachId, 1);

        BookingResponse booking = inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                        null, null, null, null, false, false, "VISA")));

        assertThat(booking.price())
                .as("the coach's configured price, not the caller's")
                .isEqualByComparingTo(LIST_PRICE);
    }

    @Test
    @DisplayName("an honest client echoing the price they were shown still books")
    void matchingEstimateIsAccepted() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        fixtures.priceSessions(coachId, LIST_PRICE);
        Long slotId = fixtures.slot(coachId, 1);

        BookingResponse booking = inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                        LIST_PRICE, null, null, null, false, false, "VISA")));

        assertThat(booking.price()).isEqualByComparingTo(LIST_PRICE);
    }

    /**
     * The double-spend. Two slots, deliberately — one slot would be caught by
     * the capacity lock that already exists, and would prove nothing about the
     * balance.
     */
    @Test
    @DisplayName("one balance, two slots, two simultaneous credit bookings: only one is paid for")
    void tokensCannotBeSpentTwice() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        fixtures.priceSessions(coachId, LIST_PRICE);
        int onePrice = LIST_PRICE.divide(new BigDecimal("100"), 0, java.math.RoundingMode.CEILING).intValueExact();
        fixtures.tokens(clientId, onePrice);   // enough for exactly one

        Long slotA = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(10, 0));
        Long slotB = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(14, 0));

        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        List<Attempt<BookingResponse>> attempts = race(2, () -> {
            Long slotId = turn.getAndIncrement() == 0 ? slotA : slotB;
            return inTransaction(() -> bookingService.createBooking(
                    new CreateBookingRequest(clientId, slotId, "IN_PERSON",
                            null, null, null, null, false, false, "TOKENS")));
        });

        assertThat(successes(attempts))
                .as("the second is told the balance is gone, having waited for the first to commit")
                .isEqualTo(1);
        assertThat(fixtures.tokenBalance(clientId))
                .as("spent once — and never driven negative, which is what a lost update looks like")
                .isZero();
        assertThat(bookingsFor(clientId)).isEqualTo(1);
    }

    private long bookingsFor(Long clientProfileId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM bookings WHERE client_profile_id = ?",
                Long.class, clientProfileId);
    }
}
