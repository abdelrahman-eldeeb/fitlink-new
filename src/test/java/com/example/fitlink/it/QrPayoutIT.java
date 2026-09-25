package com.example.fitlink.it;

import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.auth.repository.AuthSessionRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentPurpose;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.fitlink.user.repository.ClientProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Admin's Send money, over HTTP against Postgres.
 *
 * <p>The rule under test (owner decisions 2026-09-16, revised 2026-09-25): the
 * client's card money sits in admin credit and nothing but admin moves it. A
 * scan moves nothing and no longer gates the send — admin follows the booking's
 * lifecycle and sends whenever they judge it due, once, on the stored split,
 * share by share if they choose.
 * Every refusal is asserted to have moved nothing — a refused send that still
 * paid somebody would be the worst failure this feature could have.
 */
class QrPayoutIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("300.00");

    @Autowired private QrCredentialService credentialService;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private GymRepository gymRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private MembershipTierRepository membershipTierRepository;
    @Autowired private ClientMembershipRepository membershipRepository;
    @Autowired private AuthSessionRepository authSessionRepository;
    @Autowired private DisputeRepository disputeRepository;
    @Autowired private ClassScheduleRepository classScheduleRepository;
    @Autowired private ClassRegistrationRepository classRegistrationRepository;

    private Long gymId;
    private Long coachId;
    private Fixtures.Session session;
    private String payload;
    private String admin;

    @BeforeEach
    void heldSessionWithACode() {
        rateLimiter.clear();
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        session = fixtures.paidSessionFor(coachId, PRICE, SettlementStatus.HELD, LocalTime.of(9, 0));
        // An affiliated coach's split: 210 to the coach, 90 to the gym.
        jdbc.update("UPDATE payments SET coach_payout_amount = 210.00, gym_payout_amount = 90.00 WHERE id = ?",
                session.paymentId());
        payload = QrPayload.of(inTransaction(() -> credentialService.issueForBooking(
                bookingRepository.findById(session.bookingId()).orElseThrow(),
                QrSettlementMode.RELEASE_HELD).rawToken()));
        admin = fixtures.adminToken();
    }

    private HttpReply scan(String bearer) {
        return post("/api/qr/verify", bearer, null, "{\"token\":\"" + payload + "\"}");
    }

    private HttpReply sendPayment(String bearer, Long paymentId) {
        return post("/api/admin/payouts/payments/" + paymentId + "/send", bearer, null, "{}");
    }

    private HttpReply queue(String bearer) {
        return getAs(bearer, "/api/admin/payouts");
    }

    private HttpReply getAs(String bearer, String path) {
        return send(java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).GET().build());
    }

    private HttpReply coachWaiting(String bearer) {
        return getAs(bearer, "/api/coaches/" + coachId + "/payouts/waiting");
    }

    private HttpReply gymWaiting(String bearer) {
        return getAs(bearer, "/api/gyms/" + gymId + "/payouts/waiting");
    }

    private HttpReply send(java.net.http.HttpRequest request) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(request,
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private BigDecimal gymBalance() {
        return jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gymId);
    }

    private String settlement() {
        return inTransaction(() -> paymentRepository.findById(session.paymentId()).orElseThrow()
                .getSettlementStatus().name());
    }

    private void assertNothingMoved() {
        assertThat(settlement()).isEqualTo("HELD");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("the booked coach scans: the money stays in admin credit and is ready to send")
    void scanMakesItReadyButMovesNothing() {
        assertThat(scan(fixtures.tokenForCoach(coachId)).body()).contains("\"status\":\"VALID\"");

        assertNothingMoved();
        HttpReply q = queue(admin);
        assertThat(q.status()).isEqualTo(200);
        assertThat(q.body()).contains("\"id\":" + session.paymentId())
                .contains("\"status\":\"READY\"").contains("\"readyToSend\":true")
                .contains("\"coachAmount\":210.00").contains("\"gymAmount\":90.00");
    }

    @Test
    @DisplayName("admin sends it: the coach and gym are paid their split, admin credit is emptied, once")
    void adminSendsOnce() {
        scan(fixtures.tokenForGymManager(gymId));   // the coach's gym is a booked entity too

        HttpReply sent = sendPayment(admin, session.paymentId());
        assertThat(sent.status()).isEqualTo(200);
        assertThat(sent.body()).contains("\"status\":\"SENT\"");

        assertThat(settlement()).isEqualTo("RELEASED");
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);

        HttpReply again = sendPayment(admin, session.paymentId());
        assertThat(again.status()).isEqualTo(409);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(queue(admin).body()).doesNotContain("\"id\":" + session.paymentId() + ",");
    }

    @Test
    @DisplayName("paid but not scanned: nothing moves by itself, and admin may send whenever (no scan gate)")
    void unscannedIsSendableByAdmin() {
        assertThat(queue(admin).body()).contains("\"status\":\"READY\"").contains("\"readyToSend\":true")
                .contains("\"sourceStatus\":\"UPCOMING\"").contains("\"payoutModel\":\"ADMIN_DECIDES\"");
        assertNothingMoved();

        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
    }

    @Test
    @DisplayName("Send to coach, then Send to gym: each share once, each its own ledger row")
    void sharesSentSeparately() {
        String url = "/api/admin/payouts/payments/" + session.paymentId() + "/send?share=";
        assertThat(post(url + "COACH", admin, null, "{}").status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(post(url + "COACH", admin, null, "{}").status()).as("coach twice").isEqualTo(409);

        assertThat(post(url + "GYM", admin, null, "{}").status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(post(url + "GYM", admin, null, "{}").status()).as("gym twice").isEqualTo(409);
        assertThat(settlement()).isEqualTo("RELEASED");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);

        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "SELECT type, amount, coach_profile_id, gym_id, initiated_by_user_id, booking_id, reference "
                        + "FROM financial_transactions WHERE payment_id = ? AND type <> 'CLIENT_PAYMENT' ORDER BY id",
                session.paymentId());
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("type")).isEqualTo("COACH_PAYOUT");
        assertThat((BigDecimal) rows.get(0).get("amount")).isEqualByComparingTo("210.00");
        assertThat(rows.get(1).get("type")).isEqualTo("GYM_PAYOUT");
        assertThat(((Number) rows.get(1).get("gym_id")).longValue()).isEqualTo(gymId);
        for (var r : rows) {
            assertThat(r.get("initiated_by_user_id")).as("the admin who sent it").isNotNull();
            assertThat(((Number) r.get("booking_id")).longValue()).isEqualTo(session.bookingId());
        }
    }

    @Test
    @DisplayName("the database itself refuses a second payout row for the same share")
    void databaseRefusesADuplicatePayout() {
        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(200);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO financial_transactions (type, source_type, amount, reason, payment_id, coach_profile_id, reference) "
                        + "VALUES ('COACH_PAYOUT', 'BOOKING', 210.00, 'ADMIN_SEND', ?, ?, 'PO-DUPLICATE-TEST')",
                session.paymentId(), coachId))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("a booking an admin cancelled is admin's call since 2026-09-25: sendable as an override, status untouched")
    void adminCancelledIsSendableAsOverride() {
        jdbc.update("UPDATE bookings SET status = 'CANCELLED', cancelled_by = 'ADMIN', cancelled_at = now() WHERE id = ?",
                session.bookingId());
        assertThat(queue(admin).body()).contains("\"sourceStatus\":\"CANCELLED\"").contains("\"overrideNeeded\":true");
        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, session.bookingId()))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT bool_and(override_payout) FROM payout_events WHERE payment_id = ?",
                Boolean.class, session.paymentId())).isTrue();
    }

    @Test
    @DisplayName("only an admin can see or send: coach, gym and client are 403, anonymous 401")
    void adminOnly() {
        scan(fixtures.tokenForCoach(coachId));
        for (String bearer : List.of(fixtures.tokenForCoach(coachId), fixtures.tokenForGymManager(gymId),
                fixtures.tokenForClient(session.clientProfileId()))) {
            assertThat(queue(bearer).status()).isEqualTo(403);
            assertThat(sendPayment(bearer, session.paymentId()).status()).isEqualTo(403);
        }
        assertThat(post("/api/admin/payouts/payments/" + session.paymentId() + "/send", null, null, "{}").status())
                .isEqualTo(401);
        assertNothingMoved();
    }

    @Test
    @DisplayName("six admins press Send at the same instant: the coach and gym are paid exactly once")
    void concurrentSendsPayOnce() {
        scan(fixtures.tokenForCoach(coachId));

        List<Attempt<HttpReply>> attempts = race(6, () -> sendPayment(admin, session.paymentId()));

        assertThat(attempts.stream().filter(a -> a.succeeded() && a.value().status() == 200)).hasSize(1);
        assertThat(attempts.stream().filter(a -> a.succeeded() && a.value().status() == 409)).hasSize(5);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // ── the payee's view: what is waiting for me ────────────────────────────

    @Test
    @DisplayName("payee view: before the scan the coach and gym each see their own share, waiting on admin")
    void payeesSeeUnscannedShare() {
        HttpReply coach = coachWaiting(fixtures.tokenForCoach(coachId));
        assertThat(coach.status()).as(coach.body()).isEqualTo(200);
        assertThat(coach.body()).contains("\"id\":" + session.paymentId())
                .contains("\"amount\":210.00").contains("\"status\":\"READY\"")
                .doesNotContain("90.00");

        HttpReply gym = gymWaiting(fixtures.tokenForGymManager(gymId));
        assertThat(gym.status()).as(gym.body()).isEqualTo(200);
        assertThat(gym.body()).contains("\"amount\":90.00").contains("\"status\":\"READY\"")
                .doesNotContain("210.00");
    }

    @Test
    @DisplayName("payee view: after the scan it reads READY (waiting for admin), and is gone once sent")
    void payeesSeeReadyThenNothing() {
        scan(fixtures.tokenForCoach(coachId));

        assertThat(coachWaiting(fixtures.tokenForCoach(coachId)).body())
                .contains("\"status\":\"READY\"").contains("\"scannedAt\":\"");
        assertThat(gymWaiting(fixtures.tokenForGymManager(gymId)).body()).contains("\"status\":\"READY\"");
        assertNothingMoved();

        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(200);
        assertThat(coachWaiting(fixtures.tokenForCoach(coachId)).body()).isEqualTo("[]");
        assertThat(gymWaiting(fixtures.tokenForGymManager(gymId)).body()).isEqualTo("[]");
    }

    @Test
    @DisplayName("payee view: another coach or gym sees nothing of it, and cannot read someone else's")
    void payeeViewIsPrivate() {
        Long otherCoach = fixtures.coach();
        Long otherGym = fixtures.gym();
        assertThat(getAs(fixtures.tokenForCoach(otherCoach), "/api/coaches/" + otherCoach + "/payouts/waiting")
                .body()).isEqualTo("[]");
        assertThat(getAs(fixtures.tokenForGymManager(otherGym), "/api/gyms/" + otherGym + "/payouts/waiting")
                .body()).isEqualTo("[]");

        String client = fixtures.tokenForClient(session.clientProfileId());
        for (String bearer : List.of(fixtures.tokenForCoach(otherCoach), client,
                // The coach's own gym runs some of its routes — not this one.
                fixtures.tokenForGymManager(gymId))) {
            assertThat(coachWaiting(bearer).status()).isIn(403, 404);
        }
        for (String bearer : List.of(fixtures.tokenForGymManager(otherGym), client, fixtures.tokenForCoach(coachId))) {
            assertThat(gymWaiting(bearer).status()).isIn(403, 404);
        }
    }

    // ── the payee's view: class payments ────────────────────────────────────

    private record HeldClass(Long paymentId, String payload) {}

    /**
     * A card-paid place in a class at {@code classGymId}, run by {@code classCoachId}
     * (null for a class nobody is staffed onto), split 40 coach / 60 gym, held
     * in admin credit, with its QR issued.
     */
    private HeldClass heldClass(Long classGymId, Long classCoachId) {
        Long scheduleId = fixtures.classSchedule(classGymId, 10);
        if (classCoachId != null) {
            jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' WHERE id = ?", classCoachId, scheduleId);
        }
        BigDecimal price = new BigDecimal("100.00");
        BigDecimal coachShare = classCoachId == null ? BigDecimal.ZERO : new BigDecimal("40.00");
        jdbc.update("UPDATE platform_account SET credit_balance = credit_balance + ? WHERE id = 1", price);
        return inTransaction(() -> {
            var client = clientProfileRepository.findById(session.clientProfileId()).orElseThrow();
            ClassRegistration registration = classRegistrationRepository.save(ClassRegistration.builder()
                    .classSchedule(classScheduleRepository.findById(scheduleId).orElseThrow())
                    .client(client)
                    .priceEgp(price)
                    .registeredAt(LocalDateTime.now())
                    .build());
            Payment payment = paymentRepository.save(Payment.builder()
                    .classRegistration(registration)
                    .client(client)
                    .amount(price)
                    .coachPayoutAmount(coachShare)
                    .gymPayoutAmount(price.subtract(coachShare))
                    .purpose(PaymentPurpose.CLASS)
                    .status(PaymentStatus.COMPLETED)
                    .paidAt(LocalDateTime.now())
                    .settlementStatus(SettlementStatus.HELD)
                    .build());
            String raw = credentialService.issueForClass(registration, QrSettlementMode.RELEASE_HELD).rawToken();
            return new HeldClass(payment.getId(), QrPayload.of(raw));
        });
    }

    /** The row for one payment in a waiting list, or null when it is not there. */
    private static JsonNode rowFor(HttpReply reply, Long paymentId) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        try {
            for (JsonNode row : new ObjectMapper().readTree(reply.body())) {
                if ("PAYMENT".equals(row.get("source").asText()) && row.get("id").asLong() == paymentId) return row;
            }
            return null;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("class: the staffed coach sees their 40 and the class's gym its 60, READY after the gym scans, gone once sent")
    void classPaymentReachesBothPayees() {
        HeldClass c = heldClass(gymId, coachId);
        String coach = fixtures.tokenForCoach(coachId);
        String gym = fixtures.tokenForGymManager(gymId);

        JsonNode coachRow = rowFor(coachWaiting(coach), c.paymentId());
        assertThat(coachRow).as("the coach's list").isNotNull();
        assertThat(coachRow.get("purpose").asText()).isEqualTo("CLASS");
        assertThat(coachRow.get("amount").decimalValue()).isEqualByComparingTo("40.00");
        assertThat(coachRow.get("status").asText()).isEqualTo("READY");
        JsonNode gymRow = rowFor(gymWaiting(gym), c.paymentId());
        assertThat(gymRow).as("the gym's list").isNotNull();
        assertThat(gymRow.get("amount").decimalValue()).isEqualByComparingTo("60.00");

        assertThat(post("/api/qr/verify", gym, null, "{\"token\":\"" + c.payload() + "\"}").body())
                .contains("\"status\":\"VALID\"");
        assertThat(rowFor(coachWaiting(coach), c.paymentId()).get("status").asText()).isEqualTo("READY");
        assertThat(rowFor(gymWaiting(gym), c.paymentId()).get("status").asText()).isEqualTo("READY");

        assertThat(sendPayment(admin, c.paymentId()).status()).isEqualTo(200);
        assertThat(rowFor(coachWaiting(coach), c.paymentId())).isNull();
        assertThat(rowFor(gymWaiting(gym), c.paymentId())).isNull();
    }

    @Test
    @DisplayName("class: the gym paid is the class's gym, not the coach's affiliation")
    void classPaysTheClassGymNotTheAffiliation() {
        // The coach is affiliated to gymId but staffed onto another gym's class —
        // payOut credits schedule.gym for a class, so that is who must see it.
        Long classGym = fixtures.gym();
        HeldClass c = heldClass(classGym, coachId);

        assertThat(rowFor(gymWaiting(fixtures.tokenForGymManager(gymId)), c.paymentId()))
                .as("the coach's own gym is owed nothing here").isNull();
        JsonNode row = rowFor(getAs(fixtures.tokenForGymManager(classGym),
                "/api/gyms/" + classGym + "/payouts/waiting"), c.paymentId());
        assertThat(row).as("the class's gym").isNotNull();
        assertThat(row.get("amount").decimalValue()).isEqualByComparingTo("60.00");
        assertThat(rowFor(coachWaiting(fixtures.tokenForCoach(coachId)), c.paymentId())
                .get("amount").decimalValue()).isEqualByComparingTo("40.00");
    }

    @Test
    @DisplayName("class with no coach: the gym sees the whole price, and no coach is shown it")
    void unstaffedClassIsTheGymsAlone() {
        HeldClass c = heldClass(gymId, null);

        assertThat(rowFor(gymWaiting(fixtures.tokenForGymManager(gymId)), c.paymentId())
                .get("amount").decimalValue()).isEqualByComparingTo("100.00");
        assertThat(rowFor(coachWaiting(fixtures.tokenForCoach(coachId)), c.paymentId())).isNull();
    }

    // ── earnings and revenue count money once it reaches credit ─────────────
    //
    // Owner decision 2026-09-17: held money is not earnings. It counts once
    // admin sends it, on the day it arrives — not the day the client paid.

    private JsonNode report(String bearer, String path) {
        HttpReply reply = getAs(bearer, path);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        try {
            return new ObjectMapper().readTree(reply.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode coachEarnings(String period) {
        return report(fixtures.tokenForCoach(coachId), "/api/coaches/" + coachId + "/earnings?period=" + period);
    }

    private JsonNode gymRevenue(String period) {
        return report(fixtures.tokenForGymManager(gymId), "/api/gyms/" + gymId + "/revenue?period=" + period);
    }

    private static BigDecimal num(JsonNode report, String field) {
        return report.get(field).decimalValue();
    }

    @Test
    @DisplayName("earnings: a held session is not earned when paid or scanned, only once sent — dated the send")
    void heldSessionCountsOnceSent() {
        // Paid 40 days ago: counted by the day it arrived, it must still land in
        // this month; counted by the day it was paid, it would not.
        jdbc.update("UPDATE payments SET paid_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(40), session.paymentId());

        assertThat(num(coachEarnings("ALL"), "totalEarnings")).as("held").isEqualByComparingTo("0");
        assertThat(num(gymRevenue("ALL"), "coachRevenueShare")).as("held").isEqualByComparingTo("0");

        scan(fixtures.tokenForCoach(coachId));
        assertThat(num(coachEarnings("ALL"), "totalEarnings")).as("scanned, not sent").isEqualByComparingTo("0");
        assertThat(num(gymRevenue("ALL"), "totalRevenue")).as("scanned, not sent").isEqualByComparingTo("0");

        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(200);
        JsonNode coach = coachEarnings("MONTH");
        assertThat(num(coach, "sessionEarnings")).isEqualByComparingTo("210.00");
        assertThat(num(coach, "totalEarnings")).isEqualByComparingTo("210.00");
        assertThat(coach.get("sessionCount").asInt()).isEqualTo(1);
        JsonNode gym = gymRevenue("MONTH");
        assertThat(num(gym, "coachRevenueShare")).isEqualByComparingTo("90.00");
        assertThat(num(gym, "totalRevenue")).isEqualByComparingTo("90.00");
    }

    @Test
    @DisplayName("earnings: a held class counts for neither the coach nor the gym until sent")
    void heldClassCountsOnceSent() {
        HeldClass c = heldClass(gymId, coachId);
        assertThat(num(coachEarnings("ALL"), "classEarnings")).isEqualByComparingTo("0");
        assertThat(num(gymRevenue("ALL"), "classRevenue")).isEqualByComparingTo("0");

        post("/api/qr/verify", fixtures.tokenForGymManager(gymId), null, "{\"token\":\"" + c.payload() + "\"}");
        assertThat(sendPayment(admin, c.paymentId()).status()).isEqualTo(200);

        assertThat(num(coachEarnings("MONTH"), "classEarnings")).isEqualByComparingTo("40.00");
        assertThat(num(gymRevenue("MONTH"), "classRevenue")).isEqualByComparingTo("60.00");
    }

    @Test
    @DisplayName("revenue: a held membership fee is not the gym's revenue until admin sends it")
    void heldMembershipCountsOnceSent() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));
        assertThat(num(gymRevenue("ALL"), "membershipRevenue")).isEqualByComparingTo("0");

        post("/api/qr/verify", fixtures.tokenForGymManager(gymId), null, "{\"token\":\"" + m.entryPayload() + "\"}");
        assertThat(num(gymRevenue("ALL"), "membershipRevenue")).as("scanned, not sent").isEqualByComparingTo("0");
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", admin, null, "{}").status())
                .isEqualTo(200);

        assertThat(num(gymRevenue("MONTH"), "membershipRevenue")).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("earnings: money that never waited in admin credit still counts on the day it was paid")
    void neverHeldCountsWhenPaid() {
        Fixtures.Session released = fixtures.paidSessionFor(coachId, new BigDecimal("150.00"),
                SettlementStatus.RELEASED, LocalTime.of(14, 0));
        // Cash and pre-holding payments carry no released_at.
        jdbc.update("UPDATE payments SET released_at = NULL, paid_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(40), released.paymentId());

        assertThat(num(coachEarnings("ALL"), "totalEarnings")).as("the held session is left out")
                .isEqualByComparingTo("150.00");
        assertThat(num(coachEarnings("MONTH"), "totalEarnings")).as("dated the day it was paid")
                .isEqualByComparingTo("0");
    }

    // ── memberships ─────────────────────────────────────────────────────────

    private record HeldMembership(Long id, String entryPayload) {}

    /** A card-paid membership, fee held in admin credit, with a live entry pass. */
    private HeldMembership heldMembership(BigDecimal fee) {
        String clientToken = fixtures.tokenForClient(session.clientProfileId());
        Long tierId = fixtures.membershipTier(gymId, fee);
        jdbc.update("UPDATE platform_account SET credit_balance = credit_balance + ? WHERE id = 1", fee);
        return inTransaction(() -> {
            var client = clientProfileRepository.findById(session.clientProfileId()).orElseThrow();
            ClientMembership m = membershipRepository.save(ClientMembership.builder()
                    .client(client)
                    .membershipTier(membershipTierRepository.findById(tierId).orElseThrow())
                    .gym(gymRepository.findById(gymId).orElseThrow())
                    .startsAt(LocalDateTime.now().minusDays(1))
                    .expiresAt(LocalDateTime.now().plusDays(29))
                    .pricePaid(fee)
                    .settlementStatus(SettlementStatus.HELD)
                    .build());
            var device = authSessionRepository.findLiveForUser(client.getUser().getId(), LocalDateTime.now())
                    .stream().findFirst().orElseThrow();
            assertThat(clientToken).isNotBlank();
            String raw = credentialService.issueMembershipEntry(m, device).rawToken();
            return new HeldMembership(m.getId(), QrPayload.of(raw));
        });
    }

    @Test
    @DisplayName("membership: the gym scans the entry pass, admin sends the fee to the gym once")
    void membershipSend() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));
        String gym = fixtures.tokenForGymManager(gymId);
        String url = "/api/admin/payouts/memberships/" + m.id() + "/send";

        // Payable on payment (2026-09-25): no entry scan needed first.
        assertThat(queue(admin).body()).contains("\"payoutModel\":\"ON_PAYMENT\"");
        assertThat(gymBalance()).as("nothing moves by itself").isEqualByComparingTo(BigDecimal.ZERO);

        HttpReply sent = post(url, admin, null, "{}");
        assertThat(sent.status()).as(sent.body()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("500.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);   // the session is still held
        assertThat(post(url, admin, null, "{}").status()).isEqualTo(409);
        assertThat(gymBalance()).isEqualByComparingTo("500.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_transactions WHERE client_membership_id = ? "
                + "AND type = 'GYM_PAYOUT'", Long.class, m.id())).isEqualTo(1L);

        // The entry scan afterwards is loyalty and check-in only.
        assertThat(post("/api/qr/verify", gym, null, "{\"token\":\"" + m.entryPayload() + "\"}").body())
                .contains("\"status\":\"VALID\"");
        assertThat(gymBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("membership: a coach cannot scan a gym's entry pass, and only admin can send the fee")
    void membershipScannedByCoachIsNotSendable() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));

        assertThat(post("/api/qr/verify", fixtures.tokenForCoach(coachId), null,
                "{\"token\":\"" + m.entryPayload() + "\"}").body()).contains("NOT_AUTHORIZED");
        for (String bearer : List.of(fixtures.tokenForCoach(coachId), fixtures.tokenForGymManager(gymId))) {
            assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", bearer, null, "{}").status())
                    .isEqualTo(403);
        }
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("membership: after a dispute refund taken while held, admin sends only what is left")
    void membershipSendsRemainderAfterRefund() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));
        post("/api/qr/verify", fixtures.tokenForGymManager(gymId), null, "{\"token\":\"" + m.entryPayload() + "\"}");
        // A dispute resolved by admin with a 40% refund while the fee is still
        // held — through the real endpoint, so the refund's source is tested.
        Long disputeId = inTransaction(() -> disputeRepository.save(Dispute.builder()
                .clientMembership(membershipRepository.findById(m.id()).orElseThrow())
                .raisedBy(clientProfileRepository.findById(session.clientProfileId()).orElseThrow().getUser())
                .reason("IT").status(DisputeStatus.OPEN)
                .build()).getId());
        HttpReply resolved = patch("/api/disputes/" + disputeId + "/resolve", admin,
                "{\"resolutionNotes\":\"IT\",\"refundIssued\":true,\"refundPercentage\":40}");
        assertThat(resolved.status()).as(resolved.body()).isEqualTo(200);
        assertThat(gymBalance()).as("the gym never had it, so it is not taken off the gym")
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.platformBalance()).as("taken out of admin credit instead")
                .isEqualByComparingTo(PRICE.add(new BigDecimal("300.00")));

        assertThat(queue(admin).body()).contains("\"total\":300.00");
        assertThat(gymWaiting(fixtures.tokenForGymManager(gymId)).body())
                .as("the gym sees the membership's remainder, ready")
                .contains("\"source\":\"MEMBERSHIP\"").contains("\"amount\":300.00");
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", admin, null, "{}").status())
                .isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("300.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
        assertThat(num(gymRevenue("MONTH"), "membershipRevenue"))
                .as("revenue is what reached the gym, not the 500 the client was charged")
                .isEqualByComparingTo("300.00");
        // Top Performers ranks sales, held or not, so it also carries the gym's
        // 90 cut of the still-held session from setUp: 300 + 90.
        assertThat(topGymRevenue()).as("Top Performers nets the refund out too").isEqualByComparingTo("390.00");
    }

    @Test
    @DisplayName("membership: a dispute after admin's Send to client refunds only what the client still has in — never twice")
    void disputeAfterSendToClientIsNotADoubleRefund() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));
        BigDecimal clientBefore = fixtures.clientBalance(session.clientProfileId());
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send-to-client", admin, null,
                "{\"amount\":200,\"reason\":\"Customer resolution\"}").status()).isEqualTo(200);
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", admin, null, "{}").status())
                .isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("300.00");

        refundMembership(m.id(), 100);   // the whole of what is left: 300, off the gym that was sent 300
        assertThat(gymBalance()).as("not the full 500 off a gym that got 300").isEqualByComparingTo(BigDecimal.ZERO);
        Long disputeId = jdbc.queryForObject("SELECT id FROM disputes WHERE client_membership_id = ?", Long.class, m.id());
        assertThat(jdbc.queryForObject("SELECT refund_amount FROM disputes WHERE id = ?", BigDecimal.class, disputeId))
                .isEqualByComparingTo("300.00");
        assertThat(num(gymRevenue("MONTH"), "membershipRevenue")).isEqualByComparingTo(BigDecimal.ZERO);
        // 200 sent back by admin + 300 from the dispute once redeemed = the 500 paid, not 700.
        assertThat(fixtures.clientBalance(session.clientProfileId()))
                .isEqualByComparingTo(clientBefore.add(new BigDecimal("200.00")));
    }

    /** Resolves a dispute on the membership with a refund, through the real endpoint. */
    private void refundMembership(Long membershipId, int percentage) {
        Long disputeId = inTransaction(() -> disputeRepository.save(Dispute.builder()
                .clientMembership(membershipRepository.findById(membershipId).orElseThrow())
                .raisedBy(clientProfileRepository.findById(session.clientProfileId()).orElseThrow().getUser())
                .reason("IT").status(DisputeStatus.OPEN)
                .build()).getId());
        HttpReply resolved = patch("/api/disputes/" + disputeId + "/resolve", admin,
                "{\"resolutionNotes\":\"IT\",\"refundIssued\":true,\"refundPercentage\":" + percentage + "}");
        assertThat(resolved.status()).as(resolved.body()).isEqualTo(200);
    }

    /** This gym's figure in admin's Top Performers. */
    private BigDecimal topGymRevenue() {
        for (JsonNode g : report(admin, "/api/admin/top-performers").get("topGymsByRevenue")) {
            if (g.get("gymId").asLong() == gymId) return g.get("revenue").decimalValue();
        }
        throw new AssertionError("gym " + gymId + " is not in Top Performers");
    }

    @Test
    @DisplayName("membership: a refund taken after the fee reached the gym comes off its revenue too")
    void membershipRefundAfterSendNetsOutOfRevenue() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));
        post("/api/qr/verify", fixtures.tokenForGymManager(gymId), null, "{\"token\":\"" + m.entryPayload() + "\"}");
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", admin, null, "{}").status())
                .isEqualTo(200);
        assertThat(num(gymRevenue("MONTH"), "membershipRevenue")).isEqualByComparingTo("500.00");

        refundMembership(m.id(), 40);

        assertThat(gymBalance()).as("the refund came off the gym").isEqualByComparingTo("300.00");
        JsonNode revenue = gymRevenue("MONTH");
        assertThat(num(revenue, "membershipRevenue")).isEqualByComparingTo("300.00");
        assertThat(num(revenue, "totalRevenue")).isEqualByComparingTo("300.00");
        assertThat(topGymRevenue()).as("300 net, plus the held session's 90 cut").isEqualByComparingTo("390.00");
    }
}
