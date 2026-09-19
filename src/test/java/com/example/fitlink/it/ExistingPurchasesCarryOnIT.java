package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-19: every package and membership a client already
 * holds with a coach or gym that is then suspended carries on. New sales stay
 * blocked.
 *
 * <ul>
 *   <li>The client still draws and shows the pass for their own live package
 *       with a suspended coach, or membership with a suspended gym.</li>
 *   <li>Suspension cancels, refunds and shortens neither; expiry runs as usual.</li>
 *   <li>A suspended gym's affiliated coach (not suspended): sessions booked from
 *       an existing in-person package are kept at the suspension, and new ones
 *       can be booked from it. One-off paid in-person sessions are still
 *       cancelled and refunded, and still not sold, nor are new in-person
 *       packages.</li>
 *   <li>The client's own lists of those purchases load, provider named.</li>
 *   <li>A client with nothing already bought still gets nothing from the
 *       suspended party.</li>
 * </ul>
 *
 * <p>Suspended through the admin endpoint, so the suspension cascade runs.
 */
class ExistingPurchasesCarryOnIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("500.00");

    @Autowired private BookingService bookingService;

    // ── helpers ───────────────────────────────────────────────────────────

    private Long userOfClient(Long client) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
    }

    private void suspend(Long userId) {
        var reply = patch("/api/admin/users/" + userId + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    private void suspendCoach(Long coach) {
        suspend(jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach));
    }

    private void suspendGym(Long gym) {
        suspend(jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym));
    }

    private Long buyPackage(Long client, Long coachPackage) {
        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_packages WHERE client_profile_id = ? "
                + "ORDER BY id DESC LIMIT 1", Long.class, client);
    }

    private Long buyMembership(Long client, Long tier) {
        var reply = post("/api/client-memberships/purchase", fixtures.tokenForClient(client), null,
                "{\"clientProfileId\":" + client + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ? "
                + "ORDER BY id DESC LIMIT 1", Long.class, client);
    }

    private Long book(Long client, Long slot, String type, Long clientPackage, Long membership, String method) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slot, type, clientPackage == null && membership == null ? null : BigDecimal.ZERO,
                clientPackage, membership, null, false, false, method))).id();
    }

    private String bookingStatus(Long bookingId) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
    }

    private Map<String, Object> packageRow(Long clientPackage) {
        return jdbc.queryForMap("SELECT expires_at, sessions_remaining, payment_confirmation_status "
                + "FROM client_packages WHERE id = ?", clientPackage);
    }

    private Map<String, Object> membershipRow(Long membership) {
        return jdbc.queryForMap("SELECT expires_at, payment_confirmation_status "
                + "FROM client_memberships WHERE id = ?", membership);
    }

    private long refundsFor(Long clientPackage) {
        return jdbc.queryForObject("SELECT count(*) FROM payments WHERE client_package_id = ? "
                + "AND status = 'REFUNDED'", Long.class, clientPackage);
    }

    private HttpReply packagePass(Long client, Long clientPackage, String token) {
        return post("/api/users/" + userOfClient(client) + "/packages/" + clientPackage + "/pass", token, null, "{}");
    }

    private HttpReply entryPass(Long client, Long membership, String token) {
        return post("/api/users/" + userOfClient(client) + "/memberships/" + membership + "/entry-pass",
                token, null, "{}");
    }

    /** The pass drawn, and its image served to the same sign-in. */
    private void assertPassShown(Long client, HttpReply drawn, String token) {
        assertThat(drawn.status()).as(drawn.body()).isEqualTo(200);
        var m = java.util.regex.Pattern.compile("\"publicId\":\"([^\"]+)\"").matcher(drawn.body());
        assertThat(m.find()).as(drawn.body()).isTrue();
        var image = get("/api/users/" + userOfClient(client) + "/qr/" + m.group(1) + "/image", token);
        assertThat(image.status()).as(image.body()).isEqualTo(200);
    }

    private static void assertUnavailable(String what, HttpReply reply, String code) {
        assertThat(reply.status()).as(what + " " + reply.body()).isEqualTo(404);
        assertThat(reply.body()).as(what).contains("\"error\":\"" + code + "\"");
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

    // ── a suspended coach ─────────────────────────────────────────────────

    @Test
    @DisplayName("suspended coach: the client's existing package is untouched, its pass is drawn and shown, and the list names the coach")
    void suspendedCoachPackageCarriesOn() {
        Long coach = fixtures.coach();
        Long client = fixtures.client();
        Long clientPackage = buyPackage(client, fixtures.coachPackage(coach, PRICE));
        Map<String, Object> before = packageRow(clientPackage);
        String coachName = jdbc.queryForObject("SELECT u.full_name FROM users u JOIN coach_profiles c "
                + "ON c.user_id = u.id WHERE c.id = ?", String.class, coach);

        suspendCoach(coach);

        assertThat(packageRow(clientPackage)).as("not cancelled, refunded or shortened").isEqualTo(before);
        assertThat(refundsFor(clientPackage)).isZero();
        assertThat(fixtures.clientBalance(client)).as("nothing refunded").isEqualByComparingTo(BigDecimal.ZERO);

        String token = fixtures.tokenForClient(client);
        assertPassShown(client, packagePass(client, clientPackage, token), token);
        var list = get("/api/clients/" + client + "/packages", token);
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        assertThat(list.body()).contains(coachName);
    }

    @Test
    @DisplayName("suspended coach: a client with no package can't buy one, nor draw a pass on someone else's")
    void suspendedCoachNothingNew() {
        Long coach = fixtures.coach();
        Long coachPackage = fixtures.coachPackage(coach, PRICE);
        Long holder = fixtures.client();
        Long clientPackage = buyPackage(holder, coachPackage);
        suspendCoach(coach);

        Long stranger = fixtures.client();
        String token = fixtures.tokenForClient(stranger);
        assertUnavailable("buy a package", post("/api/client-packages/purchase", token, null,
                "{\"clientProfileId\":" + stranger + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"VISA\"}"), "COACH_UNAVAILABLE");
        // Under the stranger's own user, and under the holder's: neither is theirs.
        assertThat(packagePass(stranger, clientPackage, token).status()).isBetween(400, 499);
        assertThat(post("/api/users/" + userOfClient(holder) + "/packages/" + clientPackage + "/pass",
                token, null, "{}").status()).isBetween(400, 499);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM client_packages WHERE client_profile_id = ?",
                Integer.class, stranger)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qr_credentials WHERE client_package_id = ?",
                Integer.class, clientPackage)).isZero();
    }

    // ── a suspended gym ───────────────────────────────────────────────────

    @Test
    @DisplayName("suspended gym: the client's existing membership is untouched, its entry pass is drawn and shown; nobody buys a new one")
    void suspendedGymMembershipCarriesOn() {
        Long gym = fixtures.gym();
        Long tier = fixtures.membershipTier(gym, new BigDecimal("400.00"));
        Long client = fixtures.client();
        Long membership = buyMembership(client, tier);
        Map<String, Object> before = membershipRow(membership);
        String gymName = jdbc.queryForObject("SELECT business_name FROM gyms WHERE id = ?", String.class, gym);

        suspendGym(gym);

        assertThat(membershipRow(membership)).as("not cancelled, refunded or shortened").isEqualTo(before);
        assertThat(fixtures.clientBalance(client)).as("nothing refunded").isEqualByComparingTo(BigDecimal.ZERO);

        String token = fixtures.tokenForClient(client);
        assertPassShown(client, entryPass(client, membership, token), token);
        var list = get("/api/clients/" + client + "/memberships", token);
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        assertThat(list.body()).contains(gymName);

        Long stranger = fixtures.client();
        String strangerToken = fixtures.tokenForClient(stranger);
        assertUnavailable("buy a membership", post("/api/client-memberships/purchase", strangerToken, null,
                "{\"clientProfileId\":" + stranger + ",\"membershipTierId\":" + tier
                        + ",\"paymentMethod\":\"VISA\"}"), "GYM_UNAVAILABLE");
        assertThat(entryPass(stranger, membership, strangerToken).status()).isBetween(400, 499);
    }

    // ── a suspended gym's affiliated coach ────────────────────────────────

    @Test
    @DisplayName("gym suspended: sessions booked from an existing in-person package are kept, one-off paid ones cancelled and refunded")
    void cascadeKeepsPackageSessions() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long holder = fixtures.client();
        Long clientPackage = buyPackage(holder, fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON));
        Long fromPackage = book(holder, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0)),
                "IN_PERSON", clientPackage, null, null);
        Long member = fixtures.client();
        Long membership = buyMembership(member, fixtures.membershipTier(gym, new BigDecimal("400.00")));
        Long fromMembership = book(member, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(11, 0)),
                "IN_PERSON", null, membership, null);
        Long payer = fixtures.client();
        Long oneOff = book(payer, fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(13, 0)),
                "IN_PERSON", null, null, "VISA");
        Map<String, Object> before = packageRow(clientPackage);

        suspendGym(gym);

        assertThat(bookingStatus(fromPackage)).isEqualTo("CONFIRMED");
        assertThat(bookingStatus(fromMembership)).isEqualTo("CONFIRMED");
        assertThat(packageRow(clientPackage)).isEqualTo(before);
        assertThat(bookingStatus(oneOff)).isEqualTo("CANCELLED");
        assertThat(fixtures.clientBalance(payer)).as("refunded in full").isEqualByComparingTo(PRICE);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? "
                + "AND message_key = 'booking.cancelledGymSuspended'", Long.class, userOfClient(holder)))
                .as("the package holder lost nothing, so is told nothing").isZero();
    }

    @Test
    @DisplayName("gym suspended: an existing in-person package still books in-person sessions and draws its pass; no new in-person sale")
    void existingPackageStillBooks() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long inPersonPackage = fixtures.coachPackage(coach, PRICE, PackageDelivery.IN_PERSON);
        Long holder = fixtures.client();
        Long clientPackage = buyPackage(holder, inPersonPackage);
        Long first = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
        Long second = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(11, 0));
        Long paid = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(13, 0));
        suspendGym(gym);

        assertThat(bookingStatus(book(holder, first, "IN_PERSON", clientPackage, null, null)))
                .isEqualTo("CONFIRMED");
        String token = fixtures.tokenForClient(holder);
        var overHttp = post("/api/bookings", token, null, "{\"clientProfileId\":" + holder
                + ",\"availabilitySlotId\":" + second + ",\"sessionType\":\"IN_PERSON\",\"price\":0"
                + ",\"clientPackageId\":" + clientPackage + "}");
        assertThat(overHttp.status()).as(overHttp.body()).isEqualTo(201);
        assertPassShown(holder, packagePass(holder, clientPackage, token), token);

        // Paying for it instead is a new sale, and refused — the holder included.
        assertThatThrownBy(() -> book(holder, paid, "IN_PERSON", null, null, "VISA"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("in-person");
        Long stranger = fixtures.client();
        assertThatThrownBy(() -> book(stranger, paid, "IN_PERSON", null, null, "VISA"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("in-person");
        var buy = post("/api/client-packages/purchase", fixtures.tokenForClient(stranger), null,
                "{\"clientProfileId\":" + stranger + ",\"coachPackageId\":" + inPersonPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(buy.status()).as(buy.body()).isEqualTo(409);
        // Nor does someone else's package book for a stranger.
        assertThatThrownBy(() -> book(stranger, paid, "IN_PERSON", clientPackage, null, null))
                .isInstanceOf(RuntimeException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE client_profile_id = ?",
                Integer.class, stranger)).isZero();
    }
}
