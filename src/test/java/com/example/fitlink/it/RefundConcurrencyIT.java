package com.example.fitlink.it;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.PaymentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test 2 — two partial refunds of the same payment at once.
 *
 * <p>A refund is a read-modify-write: it reads what is left in the payout
 * columns, takes a percentage, and writes the remainder back. Two of those
 * interleaved is a lost update — each reads the same remainder, and the second
 * write erases the first, so the client is handed back more money than ever
 * comes off the payment. The guard is
 * {@code PaymentRepository.findByBookingIdForUpdate}, a
 * {@code PESSIMISTIC_WRITE} read that serialises the two.
 *
 * <p><b>What is asserted, and why it is the right invariant.</b> Not "the total
 * refunded is under 200.00" — two concurrent 50% refunds cannot exceed that
 * whether or not the lock is there. The invariant that actually breaks is
 * conservation: <em>every piastre promised back to the client must have come
 * off the payment and off the coach.</em> Serialised, the two refunds return
 * 100.00 and then 50.00 of what is left, and the payout column falls by exactly
 * 150.00. Unlocked, both refunds return 100.00 while the column falls by only
 * 100.00 — 50.00 conjured out of the ledger.
 *
 * <p><b>Verified able to fail.</b> Swap {@code findByBookingIdForUpdate} for
 * {@code findByBookingId} in
 * {@code PaymentServiceImpl.refundPortionOfSessionPayment}.
 */
class RefundConcurrencyIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("200.00");
    private static final BigDecimal HALF = new BigDecimal("50");

    @Autowired private PaymentService paymentService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private BookingRepository bookingRepository;

    @Test
    @DisplayName("two simultaneous 50% refunds hand back exactly what they take off the payment")
    void refundsDoNotLoseAnUpdate() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.RELEASED);
        assertThat(fixtures.coachBalance(session.coachProfileId())).isEqualByComparingTo(PRICE);

        List<Attempt<BigDecimal>> attempts = race(2, () -> inTransaction(() -> {
            Booking booking = bookingRepository.findById(session.bookingId()).orElseThrow();
            return paymentService.refundPortionOfSessionPayment(booking, HALF);
        }));

        assertThat(successes(attempts)).isEqualTo(2);

        BigDecimal promisedToClient = attempts.stream()
                .map(Attempt::value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Payment payment = paymentRepository.findById(session.paymentId()).orElseThrow();
        BigDecimal stillOwedToProviders = payment.getCoachPayoutAmount()
                .add(payment.getGymPayoutAmount() == null ? BigDecimal.ZERO : payment.getGymPayoutAmount());
        BigDecimal takenOffThePayment = PRICE.subtract(stillOwedToProviders);

        assertThat(promisedToClient)
                .as("what the client was promised is what came off the payment")
                .isEqualByComparingTo(takenOffThePayment);

        assertThat(PRICE.subtract(fixtures.coachBalance(session.coachProfileId())))
                .as("and it came off the coach's balance too, once")
                .isEqualByComparingTo(promisedToClient);

        assertThat(promisedToClient)
                .as("50% of 200.00, then 50% of the 100.00 left")
                .isEqualByComparingTo(new BigDecimal("150.00"));
    }
}
