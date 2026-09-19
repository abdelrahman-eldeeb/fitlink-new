package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-19: when a gym is suspended, its affiliated coaches'
 * in-person training is suspended with it; their online training carries on.
 *
 * <ul>
 *   <li>Nobody books an in-person slot, or buys an in-person package, from a
 *       coach whose gym is suspended. Online slots and packages still sell.</li>
 *   <li>At the moment of suspension, every upcoming one-off paid in-person
 *       booking with those coaches is cancelled and refunded like a coach
 *       cancellation — promo use back — and their online bookings are left
 *       alone. Sessions drawn from a package or membership already held carry
 *       on (ExistingPurchasesCarryOnIT).</li>
 *   <li>The coach is not suspended, and reinstating the gym re-opens in-person
 *       selling. What was cancelled stays cancelled.</li>
 * </ul>
 *
 * <p>"In person" is the slot's delivery mode for a session, and the package's
 * for a package — an affiliated coach's package is IN_PERSON or ONLINE, never
 * BOTH (PackageDelivery).
 */
class GymSuspensionPausesInPersonIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("500.00");
    private static final BigDecimal DISCOUNT = new BigDecimal("50.00");

    @Autowired private BookingService bookingService;
    @Autowired private ClientPackageService clientPackageService;
    @Autowired private PromoRedemptionService promoRedemptionService;

    private Long gym, coach;

    @BeforeEach
    void affiliatedCoach() {
        gym = fixtures.gym();
        coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private Long managerUserId(Long gymId) {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gymId);
    }

    private void suspendGym() {
        var reply = patch("/api/admin/users/" + managerUserId(gym) + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void reinstateGym() {
        var reply = patch("/api/admin/users/" + managerUserId(gym) + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private Long bookInPerson(Long client, Long slot, String promo) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "IN_PERSON", null, null, null, promo, false, false, "VISA"))).id();
    }

    private Long bookOnlineWithPackage(Long client, Long slot, Long clientPackage) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, "ONLINE", BigDecimal.ZERO, clientPackage, null, null, false, false, null))).id();
    }

    private Long buy(Long client, Long coachPackage) {
        return inTransaction(() -> clientPackageService.purchase(
                new PurchasePackageRequest(client, coachPackage, null, false, "VISA"))).id();
    }

    private String status(Long bookingId) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
    }

    private boolean canUse(String code, Long client) {
        return promoRedemptionService.validate(
                new ValidatePromoCodeRequest(code, null, null, PRICE, client)).valid();
    }

    // ── selling ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("gym suspended: its coach's in-person slot and package are refused, online ones still sell")
    void inPersonRefusedOnlineAllowed() {
        Long inPersonSlot = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
        Long onlineSlot = fixtures.slot(coach, 1, DeliveryMode.ONLINE, LocalTime.of(18, 0));
        Long inPersonPackage = fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON);
        Long onlinePackage = fixtures.coachPackage(coach, PRICE, PackageDelivery.ONLINE);
        suspendGym();

        Long client = fixtures.client();
        assertThatThrownBy(() -> bookInPerson(client, inPersonSlot, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("in-person");
        assertThatThrownBy(() -> buy(client, inPersonPackage))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("in-person");

        // Over HTTP too, as the app sees it.
        var refused = post("/api/client-packages/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + inPersonPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(refused.status()).as(refused.body()).isEqualTo(409);

        Long bought = buy(client, onlinePackage);
        Long online = bookOnlineWithPackage(client, onlineSlot, bought);
        assertThat(status(online)).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("the coach's profile says in-person is paused while the gym is suspended, and not after")
    void profileCarriesThePause() {
        String token = fixtures.tokenForClient(fixtures.client());
        assertThat(get("/api/coaches/" + coach, token).body()).contains("\"inPersonPaused\":false");
        suspendGym();
        var profile = get("/api/coaches/" + coach, token);
        assertThat(profile.status()).as("the coach is not suspended, so still found").isEqualTo(200);
        assertThat(profile.body()).contains("\"inPersonPaused\":true");
        reinstateGym();
        assertThat(get("/api/coaches/" + coach, token).body()).contains("\"inPersonPaused\":false");
    }

    // ── the cascade ───────────────────────────────────────────────────────

    @Test
    @DisplayName("on suspension: upcoming in-person bookings are cancelled and refunded in full, promo use back; online and other coaches untouched")
    void cascadeCancelsInPersonOnly() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long inPersonClient = fixtures.client();
        Long inPerson = bookInPerson(inPersonClient, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON,
                LocalTime.of(9, 0)), code);
        assertThat(canUse(code, inPersonClient)).isFalse();

        Long onlineClient = fixtures.client();
        Long online = bookOnlineWithPackage(onlineClient,
                fixtures.slot(coach, 1, DeliveryMode.ONLINE, LocalTime.of(18, 0)),
                buy(onlineClient, fixtures.coachPackage(coach, PRICE, PackageDelivery.ONLINE)));

        // An independent coach at no gym: nothing to do with this suspension.
        Long elsewhere = fixtures.coach();
        Long otherClient = fixtures.client();
        Long unrelated = bookInPerson(otherClient, fixtures.slot(elsewhere, 1), null);

        suspendGym();

        assertThat(status(inPerson)).isEqualTo("CANCELLED");
        assertThat(fixtures.clientBalance(inPersonClient))
                .as("what was actually paid, after the promo, comes back")
                .isEqualByComparingTo(PRICE.subtract(DISCOUNT));
        assertThat(canUse(code, inPersonClient)).as("the promo use comes back").isTrue();

        assertThat(status(online)).isEqualTo("CONFIRMED");
        assertThat(status(unrelated)).isEqualTo("CONFIRMED");
        assertThat(fixtures.clientBalance(otherClient)).isEqualByComparingTo(BigDecimal.ZERO);

        // The coach is told why; the client is told their session is off.
        Long coachUser = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? "
                + "AND message_key = 'account.gymSuspendedInPersonPaused'", Long.class, coachUser)).isEqualTo(1L);
        Long clientUser = jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class,
                inPersonClient);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? "
                + "AND message_key = 'booking.cancelledGymSuspended'", Long.class, clientUser)).isEqualTo(1L);
    }

    @Test
    @DisplayName("reinstating the gym re-opens in-person selling; the cancelled booking stays cancelled")
    void reinstatementReopens() {
        Long client = fixtures.client();
        Long cancelled = bookInPerson(client, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON,
                LocalTime.of(9, 0)), null);
        Long inPersonPackage = fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON);
        suspendGym();
        assertThat(status(cancelled)).isEqualTo("CANCELLED");

        reinstateGym();

        Long rebooked = bookInPerson(fixtures.client(), fixtures.slot(coach, 1, DeliveryMode.IN_PERSON,
                LocalTime.of(11, 0)), null);
        assertThat(status(rebooked)).isEqualTo("CONFIRMED");
        assertThat(buy(fixtures.client(), inPersonPackage)).isNotNull();
        assertThat(status(cancelled)).isEqualTo("CANCELLED");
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
}
