package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;
import com.example.fitlink.membership.service.ClientMembershipService;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.promo.dto.PromoDtos.PromoCodeValidationResponse;
import com.example.fitlink.promo.dto.PromoDtos.ValidatePromoCodeRequest;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decision 2026-09-18: who a promo code is for.
 *
 * <ul>
 *   <li><b>Platform-wide</b> — any client, any purchase (the default).</li>
 *   <li><b>Specific clients</b> — only the listed clients, any purchase.</li>
 *   <li><b>A coach</b> — any client, paying that coach: their sessions and
 *       their packages. Not a class they teach (the gym sells and prices the
 *       class) and not a membership.</li>
 *   <li><b>A gym</b> — any client, paying that gym: its memberships, its
 *       classes, and the sessions and packages of coaches on its books (the
 *       gym takes its share of those; an independent coach's are not the
 *       gym's).</li>
 * </ul>
 *
 * <p>and the admin may give a code any uses-per-client, including none at all.
 *
 * <p>Every rule is asserted twice: at Apply ({@code validate}, what the client
 * sees) and at checkout (the redemption itself), per purchase type, because
 * a rule the Apply button honours and checkout does not is no rule.
 */
class PromoAudienceIT extends IntegrationTestBase {

    private static final BigDecimal AMOUNT = new BigDecimal("500.00");

    @Autowired private BookingService bookingService;
    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private ClientPackageService clientPackageService;
    @Autowired private ClientMembershipService clientMembershipService;
    @Autowired private PromoRedemptionService promoRedemptionService;

    // ── the four purchase types, each at checkout ─────────────────────────

    private void book(Long client, Long coach, int hour, String code) {
        Long slotId = fixtures.slot(coach, 1, DeliveryMode.IN_PERSON, LocalTime.of(hour, 0));
        inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                client, slotId, "IN_PERSON", null, null, null, code, false, false, "VISA")));
    }

    private void buyPackage(Long client, Long coach, String code) {
        Long pkg = fixtures.coachPackage(coach, AMOUNT);
        inTransaction(() -> clientPackageService.purchase(
                new PurchasePackageRequest(client, pkg, code, false, "VISA")));
    }

    private void buyMembership(Long client, Long gym, String code) {
        Long tier = fixtures.membershipTier(gym, AMOUNT);
        inTransaction(() -> clientMembershipService.purchase(
                new PurchaseMembershipRequest(client, tier, code, "VISA")));
    }

    private void joinClass(Long client, Long classId, String code) {
        inTransaction(() -> classRegistrationService.register(classId, client, code, "VISA", null));
    }

    /** A class at the gym, taught by the coach. */
    private Long classTaughtBy(Long gym, Long coach) {
        Long classId = fixtures.classSchedule(gym, 5);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coach, classId);
        return classId;
    }

    // ── what the Apply button says ────────────────────────────────────────

    private PromoCodeValidationResponse apply(String code, Long client, Long coach, Long gym) {
        return promoRedemptionService.validate(new ValidatePromoCodeRequest(code, coach, gym, AMOUNT, client));
    }

    // ── making codes the way the admin does ───────────────────────────────

    private HttpReply create(String json) {
        return post("/api/admin/promo-codes", fixtures.adminToken(), null, json);
    }

    private String createOk(String code, String audience) {
        var reply = create("{\"code\":\"" + code + "\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + audience + "}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        return reply.body();
    }

    private String forClients(Long... clients) {
        return "\"scope\":\"CLIENT_LIST\",\"clientProfileIds\":["
                + List.of(clients).stream().map(String::valueOf).collect(Collectors.joining(",")) + "]";
    }

    private HttpReply get(String path, String token) {
        return sendGet(path, token);
    }

    // ── uses per client: no limit ─────────────────────────────────────────

    @Test
    @DisplayName("admin makes a code with no per-client limit: one client uses it three times")
    void unlimitedPerClientFromTheCreateForm() {
        String body = createOk("NOLIMIT", "\"scope\":\"PLATFORM\",\"unlimitedPerClient\":true");
        // Null = no limit; the API leaves nulls out (non_null inclusion).
        assertThat(body).doesNotContain("maxPerClient");
        assertThat(jdbc.queryForObject("SELECT max_per_client FROM promo_codes WHERE code = 'NOLIMIT'",
                Integer.class)).isNull();
        Long client = fixtures.client();

        book(client, fixtures.coach(), 8, "NOLIMIT");
        book(client, fixtures.coach(), 10, "NOLIMIT");
        book(client, fixtures.coach(), 12, "NOLIMIT");

        assertThat(fixtures.promoRedemptionCount("NOLIMIT")).isEqualTo(3);
        assertThat(apply("NOLIMIT", client, null, null).valid()).isTrue();
    }

    @Test
    @DisplayName("admin lifts an existing code's per-client limit, and can set one again")
    void unlimitedPerClientFromTheEditAction() {
        createOk("LIFTME", "\"scope\":\"PLATFORM\",\"maxPerClient\":1");
        Long id = jdbc.queryForObject("SELECT id FROM promo_codes WHERE code = 'LIFTME'", Long.class);
        Long client = fixtures.client();
        book(client, fixtures.coach(), 8, "LIFTME");
        assertThat(apply("LIFTME", client, null, null).valid()).isFalse();

        var lifted = patch("/api/admin/promo-codes/" + id + "/max-per-client", fixtures.adminToken(),
                "{\"unlimitedPerClient\":true}");
        assertThat(lifted.status()).as(lifted.body()).isEqualTo(200);
        assertThat(lifted.body()).doesNotContain("maxPerClient");
        assertThat(apply("LIFTME", client, null, null).valid()).isTrue();

        var capped = patch("/api/admin/promo-codes/" + id + "/max-per-client", fixtures.adminToken(),
                "{\"maxPerClient\":1}");
        assertThat(capped.status()).as(capped.body()).isEqualTo(200);
        assertThat(apply("LIFTME", client, null, null).valid()).isFalse();
    }

    @Test
    @DisplayName("a limit and 'no limit' together, or neither on an edit, is refused")
    void unlimitedAndALimitAreExclusive() {
        var both = create("{\"code\":\"BOTHWAYS\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"PLATFORM\",\"maxPerClient\":2,\"unlimitedPerClient\":true}");
        assertThat(both.status()).isEqualTo(400);

        createOk("EDITME", "\"scope\":\"PLATFORM\"");
        Long id = jdbc.queryForObject("SELECT id FROM promo_codes WHERE code = 'EDITME'", Long.class);
        var neither = patch("/api/admin/promo-codes/" + id + "/max-per-client", fixtures.adminToken(), "{}");
        assertThat(neither.status()).isEqualTo(400);
    }

    // ── specific clients ──────────────────────────────────────────────────

    @Test
    @DisplayName("specific clients: a listed client redeems on every purchase type")
    void listedClientRedeemsEverywhere() {
        Long a = fixtures.client();
        Long b = fixtures.client();
        Long c = fixtures.client();
        Long d = fixtures.client();
        String body = createOk("FORYOU", forClients(a, b, c, d) + ",\"unlimitedPerClient\":true");
        assertThat(body).contains("\"clientProfileIds\":[").contains("\"clientNames\":[");

        assertThat(apply("FORYOU", a, fixtures.coach(), null).valid()).isTrue();
        book(a, fixtures.coach(), 8, "FORYOU");
        buyPackage(b, fixtures.coach(), "FORYOU");
        buyMembership(c, fixtures.gym(), "FORYOU");
        joinClass(d, fixtures.classSchedule(fixtures.gym(), 5), "FORYOU");

        assertThat(fixtures.promoRedemptionCount("FORYOU")).isEqualTo(4);
    }

    @Test
    @DisplayName("specific clients: anyone else is refused at Apply with a reason, and at every checkout")
    void unlistedClientRefusedEverywhere() {
        Long listed = fixtures.client();
        createOk("NOTYOU", forClients(listed));
        Long other = fixtures.client();

        var applied = apply("NOTYOU", other, fixtures.coach(), null);
        assertThat(applied.valid()).isFalse();
        assertThat(applied.reason()).isEqualTo("NOT_FOR_CLIENT");

        assertThatThrownBy(() -> book(other, fixtures.coach(), 8, "NOTYOU"))
                .hasMessageContaining("not available to your account");
        assertThatThrownBy(() -> buyPackage(other, fixtures.coach(), "NOTYOU"))
                .hasMessageContaining("not available to your account");
        assertThatThrownBy(() -> buyMembership(other, fixtures.gym(), "NOTYOU"))
                .hasMessageContaining("not available to your account");
        assertThatThrownBy(() -> joinClass(other, fixtures.classSchedule(fixtures.gym(), 5), "NOTYOU"))
                .hasMessageContaining("not available to your account");
        assertThat(fixtures.promoRedemptionCount("NOTYOU")).isZero();
    }

    @Test
    @DisplayName("the Apply endpoint gives the reason over HTTP too")
    void notForClientReasonOverHttp() {
        createOk("HTTPNOTYOU", forClients(fixtures.client()));
        Long other = fixtures.client();
        var reply = post("/api/promo-codes/validate", fixtures.tokenForClient(other), null,
                "{\"code\":\"HTTPNOTYOU\",\"amount\":500}");
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"valid\":false").contains("\"reason\":\"NOT_FOR_CLIENT\"");
    }

    // ── a coach ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("coach code: that coach's session and package take it")
    void coachCodeOnThatCoach() {
        Long coach = fixtures.coach();
        createOk("COACHY", "\"scope\":\"COACH\",\"coachProfileId\":" + coach + ",\"unlimitedPerClient\":true");
        Long client = fixtures.client();

        assertThat(apply("COACHY", client, coach, null).valid()).isTrue();
        book(client, coach, 8, "COACHY");
        buyPackage(client, coach, "COACHY");

        assertThat(fixtures.promoRedemptionCount("COACHY")).isEqualTo(2);
    }

    @Test
    @DisplayName("coach code: refused on another coach, on a class the coach teaches, and on a membership")
    void coachCodeRefusedElsewhere() {
        Long coach = fixtures.coach();
        Long gym = fixtures.gym();
        fixtures.affiliate(coach, gym);
        createOk("COACHONLY", "\"scope\":\"COACH\",\"coachProfileId\":" + coach);
        Long other = fixtures.coach();
        Long client = fixtures.client();

        var applied = apply("COACHONLY", client, other, null);
        assertThat(applied.valid()).isFalse();
        assertThat(applied.reason()).isEqualTo("WRONG_COACH");
        assertThat(apply("COACHONLY", client, null, gym).reason()).isEqualTo("WRONG_COACH");

        assertThatThrownBy(() -> book(client, other, 8, "COACHONLY")).hasMessageContaining("not valid for this coach");
        assertThatThrownBy(() -> buyPackage(client, other, "COACHONLY")).hasMessageContaining("not valid for this coach");
        assertThatThrownBy(() -> joinClass(client, classTaughtBy(gym, coach), "COACHONLY"))
                .hasMessageContaining("not valid for this coach");
        assertThatThrownBy(() -> buyMembership(client, gym, "COACHONLY")).hasMessageContaining("not valid for this coach");
        assertThat(fixtures.promoRedemptionCount("COACHONLY")).isZero();
    }

    // ── a gym ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("gym code: its membership, its class, and its coaches' sessions and packages take it")
    void gymCodeOnThatGym() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        createOk("GYMMY", "\"scope\":\"GYM\",\"gymId\":" + gym + ",\"unlimitedPerClient\":true");

        // Apply, as each checkout screen calls it: a session or package names
        // the coach only, and the server works out the gym.
        assertThat(apply("GYMMY", fixtures.client(), coach, null).valid()).isTrue();
        assertThat(apply("GYMMY", fixtures.client(), null, gym).valid()).isTrue();

        buyMembership(fixtures.client(), gym, "GYMMY");
        joinClass(fixtures.client(), fixtures.classSchedule(gym, 5), "GYMMY");
        book(fixtures.client(), coach, 8, "GYMMY");
        buyPackage(fixtures.client(), coach, "GYMMY");

        assertThat(fixtures.promoRedemptionCount("GYMMY")).isEqualTo(4);
    }

    @Test
    @DisplayName("gym code: refused at another gym and on an independent coach")
    void gymCodeRefusedElsewhere() {
        Long gym = fixtures.gym();
        createOk("GYMONLY", "\"scope\":\"GYM\",\"gymId\":" + gym);
        Long otherGym = fixtures.gym();
        Long otherGymsCoach = fixtures.coach();
        fixtures.affiliate(otherGymsCoach, otherGym);
        Long independent = fixtures.coach();
        Long client = fixtures.client();

        var applied = apply("GYMONLY", client, null, otherGym);
        assertThat(applied.valid()).isFalse();
        assertThat(applied.reason()).isEqualTo("WRONG_GYM");
        assertThat(apply("GYMONLY", client, independent, null).reason()).isEqualTo("WRONG_GYM");

        assertThatThrownBy(() -> buyMembership(client, otherGym, "GYMONLY")).hasMessageContaining("not valid for this gym");
        assertThatThrownBy(() -> joinClass(client, fixtures.classSchedule(otherGym, 5), "GYMONLY"))
                .hasMessageContaining("not valid for this gym");
        assertThatThrownBy(() -> book(client, otherGymsCoach, 8, "GYMONLY")).hasMessageContaining("not valid for this gym");
        assertThatThrownBy(() -> book(client, independent, 10, "GYMONLY")).hasMessageContaining("not valid for this gym");
        assertThatThrownBy(() -> buyPackage(client, independent, "GYMONLY")).hasMessageContaining("not valid for this gym");
        assertThat(fixtures.promoRedemptionCount("GYMONLY")).isZero();
    }

    // ── the admin's side ──────────────────────────────────────────────────

    @Test
    @DisplayName("creating: the target must exist, and a client list must name someone")
    void audienceIsValidated() {
        var noClients = create("{\"code\":\"EMPTYLIST\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"CLIENT_LIST\",\"clientProfileIds\":[]}");
        assertThat(noClients.status()).isEqualTo(400);
        assertThat(noClients.body()).contains("at least one client");

        var ghostClient = create("{\"code\":\"GHOSTCLIENT\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"CLIENT_LIST\",\"clientProfileIds\":[" + fixtures.client() + ",999999]}");
        assertThat(ghostClient.status()).isEqualTo(404);

        var ghostCoach = create("{\"code\":\"GHOSTCOACH\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"COACH\",\"coachProfileId\":999999}");
        assertThat(ghostCoach.status()).isEqualTo(404);

        var ghostGym = create("{\"code\":\"GHOSTGYM\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"GYM\",\"gymId\":999999}");
        assertThat(ghostGym.status()).isEqualTo(404);

        var clientsOnPlatform = create("{\"code\":\"STRAYLIST\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"PLATFORM\",\"clientProfileIds\":[" + fixtures.client() + "]}");
        assertThat(clientsOnPlatform.status()).isIn(400, 409);

        // The personal referral scope is minted by the referral flow, never here.
        var personal = create("{\"code\":\"NOTHERE\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,"
                + "\"scope\":\"CLIENT\"}");
        assertThat(personal.status()).isEqualTo(400);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM promo_codes", Long.class)).isZero();
    }

    @Test
    @DisplayName("admin list shows each code's audience, and usage stats still count")
    void listShowsTheAudience() {
        Long client = fixtures.client();
        createOk("LISTED", forClients(client));
        book(client, fixtures.coach(), 8, "LISTED");

        var list = get("/api/admin/promo-codes", fixtures.adminToken());
        assertThat(list.status()).isEqualTo(200);
        String name = jdbc.queryForObject("SELECT u.full_name FROM client_profiles c JOIN users u ON u.id = c.user_id "
                + "WHERE c.id = ?", String.class, client);
        assertThat(list.body()).contains("\"scope\":\"CLIENT_LIST\"").contains(name);

        Long id = jdbc.queryForObject("SELECT id FROM promo_codes WHERE code = 'LISTED'", Long.class);
        var stats = get("/api/admin/promo-codes/" + id + "/usage", fixtures.adminToken());
        assertThat(stats.body()).contains("\"redemptionCount\":1");
    }

    @Test
    @DisplayName("the admin's picker searches clients, coaches and gyms by name or email; admin only")
    void audiencePickerSearches() {
        Long client = fixtures.client();
        String email = jdbc.queryForObject("SELECT u.email FROM client_profiles c JOIN users u ON u.id = c.user_id "
                + "WHERE c.id = ?", String.class, client);
        Long gym = fixtures.gym();
        fixtures.coach();

        var byEmail = get("/api/admin/promo-codes/audience-options?type=CLIENT&q=" + email, fixtures.adminToken());
        assertThat(byEmail.status()).as(byEmail.body()).isEqualTo(200);
        assertThat(byEmail.body()).contains("\"id\":" + client).contains(email);

        var coaches = get("/api/admin/promo-codes/audience-options?type=COACH&q=it%20coach", fixtures.adminToken());
        assertThat(coaches.body()).contains("IT coach");

        var gyms = get("/api/admin/promo-codes/audience-options?type=GYM&q=it%20gym", fixtures.adminToken());
        assertThat(gyms.body()).contains("\"id\":" + gym);

        var asClient = get("/api/admin/promo-codes/audience-options?type=CLIENT&q=it", fixtures.tokenForClient(client));
        assertThat(asClient.status()).isEqualTo(403);
    }

    private HttpReply sendGet(String path, String token) {
        try {
            var response = java.net.http.HttpClient.newHttpClient().send(
                    java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Authorization", "Bearer " + token)
                            .GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(response.statusCode(), response.body());
        } catch (Exception e) {
            throw new IllegalStateException("GET " + path + " failed", e);
        }
    }
}
