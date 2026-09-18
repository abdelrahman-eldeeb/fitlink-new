package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-18 (readiness report, round-1 answer 3): the admin
 * sets how many times each client may use a code, and whether a cancelled
 * booking gives the use back depends on who cancelled and when.
 *
 * <ul>
 *   <li>Client cancels more than 2 h ahead — the same boundary the client
 *       refund uses — the use comes back.</li>
 *   <li>Client cancels inside 2 h — the use stays spent.</li>
 *   <li>Coach cancels, gym cancels the class, or a suspension cancels it for
 *       them — the use comes back, however late.</li>
 * </ul>
 *
 * <p>Before phase_av a redemption was spent forever: cancelling anything, for
 * any reason, never gave the use back, and the admin could not choose the
 * per-client limit at all (every admin-made code was once per client).
 *
 * <p>"Can this client use the code again?" is asked through
 * {@link PromoRedemptionService#validate}, the same check the client's Apply
 * button runs, so each test asserts what the client would actually see.
 */
class PromoUseReturnedOnCancelIT extends IntegrationTestBase {

    private static final BigDecimal DISCOUNT = new BigDecimal("50.00");
    private static final BigDecimal AMOUNT   = new BigDecimal("500.00");

    @Autowired private BookingService bookingService;
    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private PromoRedemptionService promoRedemptionService;

    // ── helpers ───────────────────────────────────────────────────────────

    private Long book(Long client, Long coach, int hour, String code) {
        Long slotId = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(hour, 0));
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slotId, "IN_PERSON", null, null, null, code, false, false, "VISA"))).id();
    }

    private void startsInAnHour(Long bookingId) {
        jdbc.update("UPDATE bookings SET scheduled_start = now() + interval '1 hour', "
                + "scheduled_end = now() + interval '2 hour' WHERE id = ?", bookingId);
    }

    private int clientCancel(Long bookingId, Long client) {
        return patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(client), null).status();
    }

    private void registerForClass(Long classId, Long client, String code) {
        inTransaction(() -> classRegistrationService.register(classId, client, code, "VISA", null));
    }

    private void classStartsInAnHour(Long classId) {
        jdbc.update("UPDATE class_schedules SET class_date = (now() + interval '1 hour')::date, "
                + "start_time = (now() + interval '1 hour')::time, "
                // Ends by midnight: run after 22:00, an hour-long class would end
                // "before" it starts and break chk_class_schedules_time.
                + "end_time = CASE WHEN (now() + interval '2 hour')::date > (now() + interval '1 hour')::date "
                + "THEN time '23:59:59' ELSE (now() + interval '2 hour')::time END WHERE id = ?", classId);
    }

    /** What the client's Apply button would say right now. */
    private boolean canUse(String code, Long client) {
        return promoRedemptionService.validate(
                new ValidatePromoCodeRequest(code, null, null, AMOUNT, client)).valid();
    }

    private String createCodeAsAdmin(String code, String maxPerClient) {
        var reply = post("/api/admin/promo-codes", fixtures.adminToken(), null,
                "{\"code\":\"" + code + "\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                        + "\"scope\":\"PLATFORM\"" + (maxPerClient == null ? "" : ",\"maxPerClient\":" + maxPerClient)
                        + "}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        return reply.body();
    }

    // ── the admin's per-client limit ──────────────────────────────────────

    @Test
    @DisplayName("admin sets 2 uses per client: exactly two redemptions succeed, the third is refused")
    void adminLimitOfTwoAllowsExactlyTwo() {
        String body = createCodeAsAdmin("TWICE", "2");
        assertThat(body).contains("\"maxPerClient\":2");
        Long client = fixtures.client();
        Long coach = fixtures.coach();

        book(client, coach, 8, "TWICE");
        book(client, fixtures.coach(), 10, "TWICE");
        assertThatThrownBy(() -> book(client, fixtures.coach(), 12, "TWICE"))
                .hasMessageContaining("maximum number of times");
        assertThat(fixtures.promoRedemptionCount("TWICE")).isEqualTo(2);
    }

    @Test
    @DisplayName("the per-client limit must be a whole number of at least 1; omitted, it is 1")
    void adminLimitIsValidated() {
        var zero = post("/api/admin/promo-codes", fixtures.adminToken(), null,
                "{\"code\":\"ZERO\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                        + "\"scope\":\"PLATFORM\",\"maxPerClient\":0}");
        assertThat(zero.status()).isEqualTo(400);
        assertThat(zero.body()).contains("at least 1");

        assertThat(createCodeAsAdmin("DEFAULTED", null)).contains("\"maxPerClient\":1");
    }

    @Test
    @DisplayName("admin can change the per-client limit of an existing code")
    void adminCanChangeTheLimit() {
        createCodeAsAdmin("CHANGEME", "1");
        Long id = jdbc.queryForObject("SELECT id FROM promo_codes WHERE code = 'CHANGEME'", Long.class);
        Long client = fixtures.client();
        book(client, fixtures.coach(), 8, "CHANGEME");
        assertThat(canUse("CHANGEME", client)).isFalse();

        var reply = patch("/api/admin/promo-codes/" + id + "/max-per-client", fixtures.adminToken(),
                "{\"maxPerClient\":3}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        assertThat(reply.body()).contains("\"maxPerClient\":3");
        assertThat(canUse("CHANGEME", client)).isTrue();

        var bad = patch("/api/admin/promo-codes/" + id + "/max-per-client", fixtures.adminToken(),
                "{\"maxPerClient\":0}");
        assertThat(bad.status()).isEqualTo(400);
    }

    @Test
    @DisplayName("a client out of uses is told so with a reason the app can translate")
    void clientSeesATranslatableReason() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        book(client, fixtures.coach(), 8, code);

        var reply = post("/api/promo-codes/validate", fixtures.tokenForClient(client), null,
                "{\"code\":\"" + code + "\",\"amount\":500,\"clientProfileId\":" + client + "}");
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"valid\":false").contains("\"reason\":\"PER_CLIENT_LIMIT\"");
    }

    // ── sessions ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("client cancels more than 2h ahead: the use comes back")
    void earlyClientCancelReturnsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long bookingId = book(client, fixtures.coach(), 8, code);
        assertThat(canUse(code, client)).isFalse();

        assertThat(clientCancel(bookingId, client)).isEqualTo(200);

        assertThat(canUse(code, client)).isTrue();
        assertThat(fixtures.promoRedemptionCount(code)).as("uses counted").isZero();
    }

    @Test
    @DisplayName("client cancels inside 2h: the use stays spent")
    void lateClientCancelKeepsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long bookingId = book(client, fixtures.coach(), 8, code);
        startsInAnHour(bookingId);

        assertThat(clientCancel(bookingId, client)).isEqualTo(200);

        assertThat(canUse(code, client)).isFalse();
        assertThat(fixtures.promoRedemptionCount(code)).isEqualTo(1);
    }

    @Test
    @DisplayName("coach cancels, even inside 2h: the use comes back")
    void coachCancelReturnsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long bookingId = book(client, coach, 8, code);
        startsInAnHour(bookingId);

        var reply = patch("/api/bookings/" + bookingId + "/coach-cancel", fixtures.tokenForCoach(coach), null);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);

        assertThat(canUse(code, client)).isTrue();
    }

    @Test
    @DisplayName("coach suspended with a future promo booking: the cascade gives the use back")
    void suspensionReturnsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        book(client, coach, 8, code);
        Long coachUserId = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);

        var reply = patch("/api/admin/users/" + coachUserId + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);

        assertThat(canUse(code, client)).isTrue();
    }

    @Test
    @DisplayName("a single-use code cancelled early goes back to everyone, not just the canceller")
    void globalCapFollowsTheSameRule() {
        String code = fixtures.promoCode(DISCOUNT, true, null);
        Long first = fixtures.client();
        Long second = fixtures.client();
        Long bookingId = book(first, fixtures.coach(), 8, code);
        assertThat(canUse(code, second)).isFalse();

        assertThat(clientCancel(bookingId, first)).isEqualTo(200);

        assertThat(canUse(code, second)).isTrue();
    }

    @Test
    @DisplayName("cancelling twice gives back one use, not two")
    void doubleCancelReturnsOneUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 2);
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long first = book(client, coach, 8, code);
        book(client, fixtures.coach(), 10, code);

        assertThat(clientCancel(first, client)).isEqualTo(200);
        assertThat(clientCancel(first, client)).as("already cancelled").isEqualTo(409);
        var coachToo = patch("/api/bookings/" + first + "/coach-cancel", fixtures.tokenForCoach(coach), null);
        assertThat(coachToo.status()).isEqualTo(409);

        book(client, fixtures.coach(), 12, code);
        assertThat(canUse(code, client)).as("one use came back, and it is now spent").isFalse();
    }

    @Test
    @DisplayName("two cancels of one booking at once give back one use, not two")
    void concurrentCancelsReturnOneUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 2);
        Long client = fixtures.client();
        Long coach = fixtures.coach();
        Long first = book(client, coach, 8, code);
        book(client, fixtures.coach(), 10, code);

        var attempts = race(2, () -> inTransaction(() -> bookingService.cancelBooking(first)));
        assertThat(successes(attempts)).isGreaterThanOrEqualTo(1);

        book(client, fixtures.coach(), 12, code);
        assertThat(canUse(code, client)).isFalse();
    }

    // ── class places ──────────────────────────────────────────────────────

    @Test
    @DisplayName("client leaves a class more than 2h ahead: the use comes back")
    void earlyClassCancelReturnsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long classId = fixtures.classSchedule(fixtures.gym(), 5);
        registerForClass(classId, client, code);
        assertThat(canUse(code, client)).isFalse();

        inTransaction(() -> classRegistrationService.cancel(classId, client));

        assertThat(canUse(code, client)).isTrue();
    }

    @Test
    @DisplayName("client leaves a class inside 2h: the use stays spent")
    void lateClassCancelKeepsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long classId = fixtures.classSchedule(fixtures.gym(), 5);
        registerForClass(classId, client, code);
        classStartsInAnHour(classId);

        inTransaction(() -> classRegistrationService.cancel(classId, client));

        assertThat(canUse(code, client)).isFalse();
    }

    @Test
    @DisplayName("gym cancels the class: every registered client's use comes back")
    void gymClassCancelReturnsTheUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long client = fixtures.client();
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        registerForClass(classId, client, code);

        var reply = patch("/api/gyms/" + gym + "/classes/" + classId + "/deactivate",
                fixtures.tokenForGymManager(gym), null);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);

        assertThat(canUse(code, client)).isTrue();
    }

    @Test
    @DisplayName("a place re-taken after a late cancel: an early cancel returns only the new use")
    void retakenClassPlaceReturnsOnlyItsOwnUse() {
        String code = fixtures.promoCode(DISCOUNT, false, 2);
        Long client = fixtures.client();
        Long classId = fixtures.classSchedule(fixtures.gym(), 5);
        registerForClass(classId, client, code);
        classStartsInAnHour(classId);
        inTransaction(() -> classRegistrationService.cancel(classId, client));
        // Put the class back out of the window and take the same place again.
        jdbc.update("UPDATE class_schedules SET class_date = current_date + 30, start_time = '10:00', "
                + "end_time = '11:00' WHERE id = ?", classId);
        registerForClass(classId, client, code);
        assertThat(canUse(code, client)).as("both uses spent").isFalse();

        inTransaction(() -> classRegistrationService.cancel(classId, client));

        assertThat(canUse(code, client)).isTrue();
        assertThat(fixtures.promoRedemptionCount(code)).as("the late one still counts").isEqualTo(1);
    }
}
