package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.service.ClientPackageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

/**
 * For a card purchase, the seat does not exist unless the money reached the
 * platform's holding account.
 *
 * <h2>Why this is a test and not a reordering</h2>
 * The natural way to ask for this guarantee is "write the booking after the
 * payment". That cannot be done literally: {@code chk_payments_shape} requires
 * a {@code payments} row to name its booking, class registration or package, so
 * the payment row is not writable until the thing it pays for exists. The row
 * order is fixed by the schema.
 *
 * <p>What actually delivers the guarantee is that both happen in <b>one
 * transaction</b>. {@code createBooking}, {@code register} and
 * {@code purchase} are each {@code @Transactional}, and the escrow credit runs
 * inside them — so if the money cannot be taken, the seat is not merely
 * released, it never existed. Order within the transaction is invisible;
 * atomicity is the whole mechanism.
 *
 * <p>This test asserts that rather than trusting it, by making the escrow
 * credit fail and looking for wreckage. It is the only test in this package
 * that mocks anything, and it mocks exactly one method for exactly that reason.
 *
 * <h2>What it does not cover</h2>
 * There is no payment provider yet (Phase 8). When Paymob lands, taking the
 * money becomes an external call that a rollback cannot undo, and this
 * guarantee stops being free — a seat reserved against a charge that later
 * fails needs a compensating action. That is a Phase 8 design problem, and this
 * test will not catch it.
 */
class CardMoneyBeforeSeatIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("200.00");

    @MockitoSpyBean private EarningsCreditService earningsCreditService;

    @Autowired private BookingService bookingService;
    @Autowired private ClientPackageService clientPackageService;

    @Test
    @DisplayName("a card booking whose escrow credit fails leaves no booking, no payment, no seat")
    void bookingIsRolledBackWithTheMoney() {
        Long coachId = fixtures.coach();
        Long clientId = fixtures.client();
        Long slotId = fixtures.slot(coachId, 1);

        doThrow(new IllegalStateException("escrow unavailable"))
                .when(earningsCreditService).creditPlatform(any(), anyString());

        assertThatThrownBy(() -> inTransaction(() -> bookingService.createBooking(
                // No price estimate: the server resolves its own, and this test
                // is about what survives a rollback, not about the figure.
                new CreateBookingRequest(clientId, slotId, "INDIVIDUAL", null,
                        null, null, null, false, false, "VISA"))))
                .hasMessageContaining("escrow unavailable");

        assertThat(count("SELECT count(*) FROM bookings")).isZero();
        assertThat(count("SELECT count(*) FROM payments")).isZero();
        assertThat(count("SELECT count(*) FROM qr_credentials"))
                .as("and no credential for a session nobody paid for")
                .isZero();
        assertThat(count("SELECT count(*) FROM availability_slots WHERE is_booked = true"))
                .as("the seat was never taken")
                .isZero();
    }

    @Test
    @DisplayName("a card package purchase whose escrow credit fails leaves no package")
    void packageIsRolledBackWithTheMoney() {
        Long coachId = fixtures.coach();
        Long clientId = fixtures.client();
        Long packageId = fixtures.coachPackage(coachId, PRICE);

        doThrow(new IllegalStateException("escrow unavailable"))
                .when(earningsCreditService).creditPlatform(any(), anyString());

        assertThatThrownBy(() -> inTransaction(() -> clientPackageService.purchase(
                new PurchasePackageRequest(clientId, packageId, null, false, "VISA"))))
                .hasMessageContaining("escrow unavailable");

        assertThat(count("SELECT count(*) FROM client_packages")).isZero();
        assertThat(count("SELECT count(*) FROM payments")).isZero();
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
