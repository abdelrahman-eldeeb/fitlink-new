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
 * <p>The rule under test (owner decision 2026-09-16): the client's card money
 * sits in admin credit; a scan through the app by the booked coach or gym does
 * not move it but makes it sendable; admin sends it, once, on the stored split.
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
        return send(java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("http://localhost:" + port + "/api/admin/payouts"))
                .header("Authorization", "Bearer " + bearer).GET().build());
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
    @DisplayName("not scanned: listed as NOT_SCANNED, and sending is refused with nothing moved")
    void unscannedCannotBeSent() {
        assertThat(queue(admin).body()).contains("\"status\":\"NOT_SCANNED\"").contains("\"readyToSend\":false");

        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(409);
        assertNothingMoved();
    }

    @Test
    @DisplayName("scanned by the wrong gym or coach: refused at the scanner, so still not sendable")
    void wrongScannerDoesNotMakeItSendable() {
        assertThat(scan(fixtures.tokenForGymManager(fixtures.gym())).body()).contains("NOT_AUTHORIZED");
        assertThat(scan(fixtures.tokenForCoach(fixtures.coach())).body()).contains("NOT_AUTHORIZED");

        assertThat(queue(admin).body()).contains("\"status\":\"NOT_SCANNED\"");
        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(409);
        assertNothingMoved();
    }

    @Test
    @DisplayName("a scan by somebody who has since stopped being a party does not let admin send")
    void scannerNoLongerAPartyIsRefused() {
        scan(fixtures.tokenForGymManager(gymId));
        // The coach leaves the gym after the gym scanned.
        jdbc.update("UPDATE coach_profiles SET affiliated_gym_id = NULL, is_independent = true WHERE id = ?", coachId);

        assertThat(queue(admin).body()).contains("\"status\":\"SCANNER_NOT_BOOKED_ENTITY\"");
        assertThat(sendPayment(admin, session.paymentId()).status()).isEqualTo(409);
        assertNothingMoved();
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

        assertThat(post(url, admin, null, "{}").status()).as("not scanned yet").isEqualTo(409);

        assertThat(post("/api/qr/verify", gym, null, "{\"token\":\"" + m.entryPayload() + "\"}").body())
                .contains("\"status\":\"VALID\"");
        assertThat(gymBalance()).as("the scan moves nothing").isEqualByComparingTo(BigDecimal.ZERO);

        HttpReply sent = post(url, admin, null, "{}");
        assertThat(sent.status()).as(sent.body()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("500.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);   // the session is still held
        assertThat(post(url, admin, null, "{}").status()).isEqualTo(409);
        assertThat(gymBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("membership: a coach cannot make a gym membership sendable")
    void membershipScannedByCoachIsNotSendable() {
        HeldMembership m = heldMembership(new BigDecimal("500.00"));

        assertThat(post("/api/qr/verify", fixtures.tokenForCoach(coachId), null,
                "{\"token\":\"" + m.entryPayload() + "\"}").body()).contains("NOT_AUTHORIZED");
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", admin, null, "{}").status())
                .isEqualTo(409);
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
        assertThat(post("/api/admin/payouts/memberships/" + m.id() + "/send", admin, null, "{}").status())
                .isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("300.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
    }
}
