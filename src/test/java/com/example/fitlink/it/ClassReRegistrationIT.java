package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A client who cancels a class place and takes it again is a second purchase:
 * a second payment, a second refund on the second cancel, and nothing more
 * taken off the first.
 *
 * <p>The bug this pins (found 2026-09-19): registering reused the cancelled
 * {@code class_registrations} row, and {@code recordClassPayment} is idempotent
 * per registration id, so the second place recorded no payment at all. A
 * second cancel then refunded out of the <em>first</em> payment — nothing after
 * an early first cancel, or the first cancel's kept half (money already owed
 * to the gym) after a late one. The fix: a place taken again is a new row
 * ({@code phase_ba}), like a booking.
 *
 * <p>The same sequence on a session booking is here as a control: bookings
 * already get a new row per booking.
 */
class ClassReRegistrationIT extends IntegrationTestBase {

    private static final BigDecimal CLASS = new BigDecimal("100.00");
    private static final BigDecimal SESSION = new BigDecimal("500.00");

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private BookingService bookingService;

    // ── fixtures ─────────────────────────────────────────────────────────

    private void register(Long classId, Long clientId, String promoCode) {
        inTransaction(() -> classRegistrationService.register(classId, clientId, promoCode, "VISA", null));
    }

    private void cancel(Long classId, Long clientId) {
        inTransaction(() -> classRegistrationService.cancel(classId, clientId));
    }

    /** Ends by 23:59:59, so an hour-long class run after 22:00 stays inside one day. */
    private void startsInAnHour(Long classId) {
        jdbc.update("UPDATE class_schedules SET class_date = (now() + interval '1 hour')::date, "
                + "start_time = (now() + interval '1 hour')::time, "
                + "end_time = CASE WHEN (now() + interval '2 hour')::date > (now() + interval '1 hour')::date "
                + "THEN time '23:59:59' ELSE (now() + interval '2 hour')::time END WHERE id = ?", classId);
    }

    private void backToNextMonth(Long classId) {
        jdbc.update("UPDATE class_schedules SET class_date = current_date + 30, start_time = '10:00', "
                + "end_time = '11:00' WHERE id = ?", classId);
    }

    /** Every payment ever taken for this client's places on this class, oldest first. */
    private List<String> payments(Long classId, Long clientId) {
        return jdbc.queryForList("""
                SELECT p.status || '/' || p.settlement_status || '/' || (p.coach_payout_amount + p.gym_payout_amount)
                  FROM payments p JOIN class_registrations r ON r.id = p.class_registration_id
                 WHERE r.class_schedule_id = ? AND r.client_profile_id = ? ORDER BY p.id
                """, String.class, classId, clientId);
    }

    private int availableSlots(Long classId) {
        return jdbc.queryForObject("SELECT available_slots FROM class_schedules WHERE id = ?", Integer.class, classId);
    }

    // ── classes ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Early cancel, register again, cancel again: two payments, each refunded once")
    void earlyCancelThenRegisterAgainPaysAndRefundsAgain() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long client = fixtures.client();

        register(classId, client, null);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(CLASS);
        cancel(classId, client);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(CLASS);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);

        register(classId, client, null);
        assertThat(payments(classId, client)).as("the second place is paid for, on its own payment")
                .containsExactly("REFUNDED/HELD/0.00", "COMPLETED/HELD/100.00");
        assertThat(fixtures.platformBalance()).as("the new card payment is held").isEqualByComparingTo(CLASS);

        cancel(classId, client);
        assertThat(fixtures.clientBalance(client)).as("refunded for each place, once each")
                .isEqualByComparingTo(CLASS.add(CLASS));
        assertThat(payments(classId, client)).containsExactly("REFUNDED/HELD/0.00", "REFUNDED/HELD/0.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(availableSlots(classId)).isEqualTo(5);
    }

    @Test
    @DisplayName("Late cancel, register again, cancel early: the new payment comes back; the first kept half stays the gym's")
    void lateCancelThenRegisterAgainNeverRefundsTheKeptHalf() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long client = fixtures.client();

        register(classId, client, null);
        startsInAnHour(classId);
        cancel(classId, client);
        BigDecimal half = new BigDecimal("50.00");
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(half);

        backToNextMonth(classId);
        register(classId, client, null);
        cancel(classId, client);

        assertThat(fixtures.clientBalance(client)).as("half of the first place, all of the second")
                .isEqualByComparingTo(half.add(CLASS));
        assertThat(payments(classId, client)).as("the kept half is untouched and still sendable")
                .containsExactly("COMPLETED/HELD/50.00", "REFUNDED/HELD/0.00");
        assertThat(fixtures.platformBalance()).as("escrow still holds the kept half").isEqualByComparingTo(half);
    }

    @Test
    @DisplayName("Each place gets its own row and its own code; only one place is live at a time")
    void eachPlaceIsItsOwnRow() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long client = fixtures.client();

        register(classId, client, null);
        cancel(classId, client);
        register(classId, client, null);

        List<String> rows = jdbc.queryForList("SELECT status FROM class_registrations "
                + "WHERE class_schedule_id = ? AND client_profile_id = ? ORDER BY id", String.class, classId, client);
        assertThat(rows).containsExactly("CANCELLED", "REGISTERED");
        Long live = jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? AND status = 'REGISTERED'", Long.class, classId, client);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qr_credentials WHERE class_registration_id = ? "
                + "AND status = 'ACTIVE'", Integer.class, live)).as("the new place has a live code").isEqualTo(1);
        assertThat(availableSlots(classId)).isEqualTo(4);

        // A second register while the place is live is still refused.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> register(classId, client, null))
                .hasMessageContaining("already registered");
    }

    @Test
    @DisplayName("A promo on each place: one redemption per place, each closed by its own cancel")
    void promoRedemptionFollowsItsOwnPlace() {
        String code = fixtures.promoCode(new BigDecimal("20.00"), false, 5);
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long client = fixtures.client();

        register(classId, client, code);
        cancel(classId, client);
        register(classId, client, code);

        List<String> redemptions = jdbc.queryForList("""
                SELECT r.context_id || '/' || (r.cancelled_at IS NOT NULL) || '/' || r.use_returned
                  FROM promo_code_redemptions r ORDER BY r.id
                """, String.class);
        List<Long> places = jdbc.queryForList("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? ORDER BY id", Long.class, classId, client);
        assertThat(redemptions).containsExactly(
                places.get(0) + "/true/true",
                places.get(1) + "/false/false");
        assertThat(payments(classId, client)).as("the discount applies to the second payment too")
                .containsExactly("REFUNDED/HELD/0.00", "COMPLETED/HELD/80.00");

        cancel(classId, client);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(new BigDecimal("160.00"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promo_code_redemptions WHERE use_returned",
                Integer.class)).isEqualTo(2);
    }

    // ── sessions: already a new row per booking; the control ─────────────

    @Test
    @DisplayName("Session: cancel and book the same slot again — two bookings, two payments, each refunded once")
    void sessionRebookOnSameSlotIsAFreshPurchase() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 3);
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        java.util.function.Supplier<Long> book = () -> inTransaction(() -> bookingService.createBooking(
                new CreateBookingRequest(client, slot, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();

        Long first = book.get();
        assertThat(patch("/api/bookings/" + first + "/cancel", token, null).status()).isEqualTo(200);
        Long second = book.get();
        assertThat(second).isNotEqualTo(first);
        assertThat(patch("/api/bookings/" + second + "/cancel", token, null).status()).isEqualTo(200);

        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(SESSION.add(SESSION));
        assertThat(jdbc.queryForList("SELECT status FROM payments WHERE booking_id IN (?, ?) ORDER BY id",
                String.class, first, second)).containsExactly("REFUNDED", "REFUNDED");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("A class the gym called off takes no new registrations")
    void aCancelledClassTakesNoRegistrations() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long client = fixtures.client();

        jdbc.update("UPDATE class_schedules SET is_active = false WHERE id = ?", classId);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> register(classId, client, null))
                .hasMessageContaining("cancelled");
        assertThat(payments(classId, client)).as("no money taken for a cancelled class").isEmpty();
        assertThat(availableSlots(classId)).isEqualTo(5);
    }
}
