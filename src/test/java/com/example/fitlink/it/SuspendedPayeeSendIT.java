package com.example.fitlink.it;

import com.example.fitlink.auth.repository.AuthSessionRepository;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Owner rule, 2026-09-18 (round 2, decision B): no suspended coach or gym is
 * paid out of admin credit. Send money is refused while the payee is
 * suspended, the money stays HELD — not refunded, not lost — and becomes
 * sendable again the moment they are reinstated. Admin's queue and the other
 * party's "Waiting to be paid out" say why: PAYEE_SUSPENDED.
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
    @DisplayName("coach suspended: Send is refused and the money stays held; reinstated, it sends")
    void suspendedCoachIsNotPaidUntilReinstated() {
        assertThat(queueRow()).contains("\"status\":\"READY\"");

        assertThat(suspend(coachUser())).isEqualTo(200);

        assertThat(queueRow()).contains("\"status\":\"PAYEE_SUSPENDED\"").contains("\"readyToSend\":false");
        HttpReply refused = sendPayment();
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).contains("suspended");
        assertNothingMoved();
        // The gym on the same payment sees why its share is waiting.
        assertThat(getAs(fixtures.tokenForGymManager(gymId), "/api/gyms/" + gymId + "/payouts/waiting").body())
                .contains("\"status\":\"PAYEE_SUSPENDED\"");

        assertThat(reinstate(coachUser())).isEqualTo(200);

        assertThat(queueRow()).contains("\"status\":\"READY\"");
        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("gym suspended: Send is refused and the money stays held; reinstated, it sends")
    void suspendedGymIsNotPaidUntilReinstated() {
        assertThat(suspend(gymManager())).isEqualTo(200);

        assertThat(queueRow()).contains("\"status\":\"PAYEE_SUSPENDED\"").contains("\"readyToSend\":false");
        assertThat(sendPayment().status()).isEqualTo(409);
        assertNothingMoved();
        assertThat(getAs(fixtures.tokenForCoach(coachId), "/api/coaches/" + coachId + "/payouts/waiting").body())
                .contains("\"status\":\"PAYEE_SUSPENDED\"");

        assertThat(reinstate(gymManager())).isEqualTo(200);

        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("210.00");
        assertThat(gymBalance()).isEqualByComparingTo("90.00");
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

        assertThat(queueRow()).contains("\"status\":\"PAYEE_SUSPENDED\"");
        assertThat(sendPayment().status()).isEqualTo(409);
        assertThat(settlement()).isEqualTo("COMPLETED/HELD");

        assertThat(reinstate(coachUser())).isEqualTo(200);
        assertThat(sendPayment().status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("105.00");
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
