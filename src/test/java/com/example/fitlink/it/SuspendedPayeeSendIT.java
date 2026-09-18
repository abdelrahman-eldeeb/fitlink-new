package com.example.fitlink.it;

import com.example.fitlink.auth.repository.AuthSessionRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.qr.service.QrPayoutService;
import com.example.fitlink.reporting.model.ReportPeriod;
import com.example.fitlink.reporting.service.CoachEarningsService;
import com.example.fitlink.reporting.service.GymRevenueService;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.membership.repository.MembershipTierRepository;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.service.QrCredentialService;
import com.example.fitlink.qr.service.QrPayload;
import com.example.fitlink.qr.service.QrRateLimiter;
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
 * Owner rule, 2026-09-18 (round 2, decision B): no suspended coach or gym is
 * paid out of admin credit. Send money is refused while the payee is
 * suspended, the money stays HELD — not refunded, not lost — and becomes
 * sendable again the moment they are reinstated. Admin's queue and the
 * suspended party's "Waiting to be paid out" say why: PAYEE_SUSPENDED.
 *
 * <p>Owner rule, 2026-09-19: a payment split between a coach and a gym is two
 * shares. With one side suspended, Send pays the other side's share on its own;
 * the suspended side's stays HELD and sends after reinstatement. Each share is
 * sent exactly once, and counts as earnings/revenue from the day it is sent.
 *
 * <p>The session here is marked COMPLETED after the scan so that the coach's
 * suspension cascade, which cancels and refunds <em>upcoming</em> bookings,
 * leaves it alone: this is money for a session that happened.
 */
class SuspendedPayeeSendIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("300.00");

    @Autowired private QrCredentialService credentialService;
    @Autowired private QrRateLimiter rateLimiter;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private GymRepository gymRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private MembershipTierRepository membershipTierRepository;
    @Autowired private ClientMembershipRepository membershipRepository;
    @Autowired private AuthSessionRepository authSessionRepository;
    @Autowired private QrPayoutService payoutService;
    @Autowired private com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    @Autowired private PaymentService paymentService;
    @Autowired private CoachEarningsService coachEarningsService;
    @Autowired private GymRevenueService gymRevenueService;

    private Long gymId;
    private Long coachId;
    private Fixtures.Session session;
    private String admin;

    @BeforeEach
    void scannedHeldSession() {
        rateLimiter.clear();
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        session = fixtures.paidSessionFor(coachId, PRICE, SettlementStatus.HELD, LocalTime.of(9, 0));
        jdbc.update("UPDATE payments SET coach_payout_amount = 210.00, gym_payout_amount = 90.00 WHERE id = ?",
                session.paymentId());
        String payload = QrPayload.of(inTransaction(() -> credentialService.issueForBooking(
                bookingRepository.findById(session.bookingId()).orElseThrow(),
                QrSettlementMode.RELEASE_HELD).rawToken()));
        assertThat(post("/api/qr/verify", fixtures.tokenForCoach(coachId), null,
                "{\"token\":\"" + payload + "\"}").body()).contains("\"status\":\"VALID\"");
        jdbc.update("UPDATE bookings SET status = 'COMPLETED' WHERE id = ?", session.bookingId());
        admin = fixtures.adminToken();
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private Long coachUser() {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachId);
    }

    private Long gymManager() {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gymId);
    }

    private int suspend(Long userId) {
        return patch("/api/admin/users/" + userId + "/suspend", admin,
                "{\"reason\":\"IT\",\"durationDays\":null}").status();
    }

    private int reinstate(Long userId) {
        return patch("/api/admin/users/" + userId + "/status", admin, "{\"status\":\"ACTIVE\"}").status();
    }

    private HttpReply sendPayment() {
        return post("/api/admin/payouts/payments/" + session.paymentId() + "/send", admin, null, "{}");
    }

    private HttpReply getAs(String bearer, String path) {
        try {
            var r = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder()
                            .uri(java.net.URI.create("http://localhost:" + port + path))
                            .header("Authorization", "Bearer " + bearer).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The admin queue's row for this session, as JSON text. */
    private String queueRow() {
        String body = getAs(admin, "/api/admin/payouts").body();
        int at = body.indexOf("\"id\":" + session.paymentId() + ",");
        assertThat(at).as("the payment is still in the queue: %s", body).isGreaterThanOrEqualTo(0);
        int end = body.indexOf('}', at);
        return body.substring(at, end);
    }

    /**
     * The coach's "Waiting to be paid out", as JSON. Read through the service
     * rather than the endpoint: a suspended account cannot sign in, and what
     * it would see once reinstated is the point.
     */
    private String coachWaiting() {
        return json(payoutService.waitingForCoach(coachId));
    }

    private String gymWaiting() {
        return json(payoutService.waitingForGym(gymId));
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private BigDecimal coachEarnings() {
        return inTransaction(() -> coachEarningsService.getEarnings(coachId, ReportPeriod.ALL)).totalEarnings();
    }

    private BigDecimal gymRevenue() {
        return inTransaction(() -> gymRevenueService.getRevenue(gymId, ReportPeriod.ALL)).coachRevenueShare();
    }

    private BigDecimal gymBalance() {
        return jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gymId);
    }

    private String settlement() {
        return jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments WHERE id = ?",
                String.class, session.paymentId());
    }

    private void assertNothingMoved() {
        assertThat(settlement()).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // ── session payouts ──────────────────────────────────────────────────

    @Test
    @DisplayName("coach suspended: Send pays the gym its share now; the coach's waits and sends once reinstated")
    void suspendedCoachsShareWaitsTheGymsDoesNot() {
        assertThat(queueRow()).contains("\"status\":\"READY\"");

        assertThat(suspend(coachUser())).isEqualTo(200);

        assertThat(queueRow()).contains("\"status\":\"READY\"").contains("\"readyToSend\":true")
                .contains("\"coachStatus\":\"PAYEE_SUSPENDED\"").contains("\"gymStatus\":\"READY\"");
        assertThat(coachWaiting()).contains("\"status\":\"PAYEE_SUSPENDED\"");
        assertThat(gymWaiting()).contains("\"status\":\"READY\"");

        HttpReply sent = sendPayment();
        assertThat(sent.status()).isEqualTo(200);
        assertThat(sent.body()).contains("\"total\":90.00").contains("\"gymStatus\":\"SENT\"")
                .contains("\"coachStatus\":\"PAYEE_SUSPENDED\"");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.platformBalance()).as("the coach's share is still held").isEqualByComparingTo("210.00");
        assertThat(settlement()).isEqualTo("COMPLETED/HELD");

        // What is left is the suspended coach's share, and only that.
        assertThat(queueRow()).contains("\"status\":\"PAYEE_SUSPENDED\"").contains("\"readyToSend\":false")
                .contains("\"total\":210.00").contains("\"gymStatus\":\"SENT\"");
        assertThat(gymWaiting()).as("the gym has been paid").doesNotContain("\"id\":" + session.paymentId() + ",");
        assertThat(coachWaiting()).contains("\"status\":\"PAYEE_SUSPENDED\"").contains("\"amount\":210.00");
        HttpReply again = sendPayment();
        assertThat(again.status()).as("nothing more to send while the coach is suspended").isEqualTo(409);
        assertThat(again.body()).contains("suspended");
        assertThat(gymBalance()).as("not paid twice").isEqualByComparingTo("90.00");
        // Revenue counts the gym's share now it has arrived; earnings do not count the coach's yet.
        assertThat(gymRevenue()).isEqualByComparingTo("90.00");
        assertThat(coachEarnings()).isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(reinstate(coachUser())).isEqualTo(200);

        assertThat(queueRow()).contains("\"status\":\"READY\"").contains("\"coachStatus\":\"READY\"");
        HttpReply rest = sendPayment();
        assertThat(rest.status()).isEqualTo(200);
        assertThat(rest.body()).contains("\"total\":210.00");
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(settlement()).isEqualTo("COMPLETED/RELEASED");
        assertThat(getAs(admin, "/api/admin/payouts").body()).doesNotContain("\"id\":" + session.paymentId() + ",");
        assertThat(sendPayment().status()).isEqualTo(409);
        assertThat(coachEarnings()).isEqualByComparingTo("210.00");
        assertThat(gymRevenue()).as("the gym's share counted once").isEqualByComparingTo("90.00");
    }

    @Test
    @DisplayName("gym suspended: Send pays the coach now; the gym's share waits and sends once reinstated")
    void suspendedGymsShareWaitsTheCoachsDoesNot() {
        assertThat(suspend(gymManager())).isEqualTo(200);

        assertThat(queueRow()).contains("\"readyToSend\":true").contains("\"gymStatus\":\"PAYEE_SUSPENDED\"");
        assertThat(gymWaiting()).contains("\"status\":\"PAYEE_SUSPENDED\"");
        assertThat(coachWaiting()).contains("\"status\":\"READY\"");
        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo("90.00");
        assertThat(sendPayment().status()).isEqualTo(409);
        assertThat(coachEarnings()).isEqualByComparingTo("210.00");
        assertThat(gymRevenue()).isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(reinstate(gymManager())).isEqualTo(200);

        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).as("the coach is not paid again").isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(settlement()).isEqualTo("COMPLETED/RELEASED");
        assertThat(gymRevenue()).isEqualByComparingTo("90.00");
    }

    @Test
    @DisplayName("both suspended: nothing is sent")
    void bothSuspendedSendsNothing() {
        assertThat(suspend(coachUser())).isEqualTo(200);
        assertThat(suspend(gymManager())).isEqualTo(200);

        assertThat(queueRow()).contains("\"status\":\"PAYEE_SUSPENDED\"").contains("\"readyToSend\":false");
        assertThat(sendPayment().status()).isEqualTo(409);
        assertNothingMoved();
    }

    /**
     * Five Sends at once with the coach suspended: the gym's share goes out
     * once. Then, reinstated, five more: the coach's goes out once. Each share
     * is claimed by a conditional UPDATE, so exactly one caller wins it.
     */
    @Test
    @DisplayName("Send pressed five times at once, before and after reinstatement: each share is paid exactly once")
    void concurrentSendsPayEachShareOnce() {
        assertThat(suspend(coachUser())).isEqualTo(200);
        List<Attempt<Object>> first = race(5, () -> inTransaction(() -> payoutService.sendPayment(session.paymentId(), null)));
        assertThat(first.stream().filter(Attempt::succeeded).count()).as("%s", first).isEqualTo(1);
        assertThat(first.stream().filter(a -> !a.succeeded()).allMatch(a -> a.error() instanceof ConflictException))
                .as("%s", first).isTrue();
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo("210.00");

        assertThat(reinstate(coachUser())).isEqualTo(200);
        List<Attempt<Object>> second = race(5, () -> inTransaction(() -> payoutService.sendPayment(session.paymentId(), null)));
        assertThat(second.stream().filter(Attempt::succeeded).count()).as("%s", second).isEqualTo(1);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(settlement()).isEqualTo("COMPLETED/RELEASED");
    }

    /**
     * A full refund after the gym was paid its share but while the coach's
     * still waits: each share comes back from where it actually is — the
     * gym's off the gym, the coach's out of admin credit.
     */
    @Test
    @DisplayName("a refund after one share was sent takes each share back from where it is")
    void refundAfterOneShareSentComesFromTheRightPlaces() {
        assertThat(suspend(coachUser())).isEqualTo(200);
        assertThat(sendPayment().status()).isEqualTo(200);

        BigDecimal refunded = inTransaction(() -> paymentService.refundPortionOfSessionPayment(
                bookingRepository.findById(session.bookingId()).orElseThrow(), new BigDecimal("100")));

        assertThat(refunded).isEqualByComparingTo(PRICE);
        assertThat(gymBalance()).as("the gym's share came back off the gym").isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.platformBalance()).as("the coach's share came out of escrow").isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(settlement()).startsWith("REFUNDED");
        assertThat(gymRevenue()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("a late-cancellation half is held too while its coach is suspended")
    void lateCancellationHalfWaitsForReinstatement() {
        // The client cancelled late: half back, half held, sendable without a scan.
        jdbc.update("UPDATE bookings SET status = 'CANCELLED' WHERE id = ?", session.bookingId());
        jdbc.update("UPDATE payments SET coach_payout_amount = 105.00, gym_payout_amount = 45.00 WHERE id = ?",
                session.paymentId());
        jdbc.update("UPDATE platform_account SET credit_balance = 150.00 WHERE id = 1");
        assertThat(queueRow()).contains("\"status\":\"LATE_CANCELLATION\"");

        assertThat(suspend(coachUser())).isEqualTo(200);

        // The gym's part of the kept half is not the suspended coach's: it goes now.
        assertThat(queueRow()).contains("\"status\":\"LATE_CANCELLATION\"")
                .contains("\"coachStatus\":\"PAYEE_SUSPENDED\"").contains("\"gymStatus\":\"LATE_CANCELLATION\"");
        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("45.00");
        assertThat(queueRow()).contains("\"status\":\"PAYEE_SUSPENDED\"");
        assertThat(sendPayment().status()).isEqualTo(409);
        assertThat(settlement()).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(reinstate(coachUser())).isEqualTo(200);
        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("105.00");
        assertThat(gymBalance()).isEqualByComparingTo("45.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // ── membership payouts ───────────────────────────────────────────────

    @Test
    @DisplayName("membership: a suspended gym's fee stays held; reinstated, it sends")
    void suspendedGymMembershipWaits() {
        BigDecimal fee = new BigDecimal("500.00");
        String clientToken = fixtures.tokenForClient(session.clientProfileId());
        Long tierId = fixtures.membershipTier(gymId, fee);
        jdbc.update("UPDATE platform_account SET credit_balance = credit_balance + ? WHERE id = 1", fee);
        record Held(Long id, String payload) {}
        Held m = inTransaction(() -> {
            var client = clientProfileRepository.findById(session.clientProfileId()).orElseThrow();
            ClientMembership saved = membershipRepository.save(ClientMembership.builder()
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
            return new Held(saved.getId(), QrPayload.of(credentialService.issueMembershipEntry(saved, device).rawToken()));
        });
        assertThat(post("/api/qr/verify", fixtures.tokenForGymManager(gymId), null,
                "{\"token\":\"" + m.payload() + "\"}").body()).contains("\"status\":\"VALID\"");
        String url = "/api/admin/payouts/memberships/" + m.id() + "/send";

        assertThat(suspend(gymManager())).isEqualTo(200);

        assertThat(getAs(admin, "/api/admin/payouts").body()).contains("\"status\":\"PAYEE_SUSPENDED\"");
        assertThat(post(url, admin, null, "{}").status()).isEqualTo(409);
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(jdbc.queryForObject("SELECT settlement_status FROM client_memberships WHERE id = ?",
                String.class, m.id())).isEqualTo("HELD");

        assertThat(reinstate(gymManager())).isEqualTo(200);
        assertThat(post(url, admin, null, "{}").status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo(fee);
    }
}
