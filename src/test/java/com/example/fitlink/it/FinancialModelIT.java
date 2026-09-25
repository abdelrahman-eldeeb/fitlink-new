package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.payment.model.SettlementStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The four financial models, over HTTP against Postgres (owner brief
 * 2026-09-25):
 * <ul>
 *   <li>package and membership: the client pays, the money sits in admin
 *       credit, the purchase is active at once and the coach/gym payout is due
 *       at once — no scan, no usage, no expiry first;</li>
 *   <li>booking: payment does not pay anybody; admin sends when they choose.</li>
 * </ul>
 * Every movement leaves one {@code financial_transactions} row naming its
 * source, and the payout rows cannot be written twice.
 */
class FinancialModelIT extends IntegrationTestBase {

    private static final BigDecimal PACKAGE_PRICE = new BigDecimal("5000.00");

    private Long gymId;
    private Long coachId;
    private Long clientId;
    private String admin;

    @BeforeEach
    void world() {
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);   // the gym's configured cut: 30%
        clientId = fixtures.client();
        admin = fixtures.adminToken();
    }

    private Long buyPackage() {
        Long coachPackage = fixtures.coachPackage(coachId, PACKAGE_PRICE, PackageDelivery.IN_PERSON);
        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(clientId), null,
                "{\"clientProfileId\":" + clientId + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_packages WHERE client_profile_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, clientId);
    }

    private Long buyMembership(BigDecimal fee) {
        Long tier = fixtures.membershipTier(gymId, fee);
        var reply = post("/api/client-memberships/purchase", fixtures.tokenForClient(clientId), null,
                "{\"clientProfileId\":" + clientId + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, clientId);
    }

    private HttpReply get(String path, String bearer) {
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

    private BigDecimal gymBalance() {
        return jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gymId);
    }

    private List<Map<String, Object>> ledger(String column, Long id) {
        return jdbc.queryForList("SELECT * FROM financial_transactions WHERE " + column + " = ? ORDER BY id", id);
    }

    @Test
    @DisplayName("package: payment recorded, package active, payout due at once and sent on the configured split")
    void packagePayoutImmediatelyEligible() {
        Long pkg = buyPackage();
        Long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?", Long.class, pkg);

        // Paid and active, money in admin credit, nobody paid yet.
        assertThat(jdbc.queryForObject("SELECT payment_confirmation_status FROM client_packages WHERE id = ?",
                String.class, pkg)).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("SELECT settlement_status FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo(SettlementStatus.HELD.name());
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        var payment = ledger("payment_id", paymentId);
        assertThat(payment).hasSize(1);
        assertThat(payment.get(0).get("type")).isEqualTo("CLIENT_PAYMENT");
        assertThat(payment.get(0).get("source_type")).isEqualTo("PACKAGE");
        assertThat((BigDecimal) payment.get(0).get("amount")).isEqualByComparingTo(PACKAGE_PRICE);

        // Due at once — no scan, no session used.
        String queue = get("/api/admin/payouts", admin).body();
        assertThat(queue).contains("\"id\":" + paymentId).contains("\"payoutModel\":\"ON_PAYMENT\"");

        assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", admin, null, "{}").status())
                .isEqualTo(200);
        // 70 / 30 from the coach's configured share, not hard-coded here.
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("3500.00");
        assertThat(gymBalance()).isEqualByComparingTo("1500.00");
        assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send", admin, null, "{}").status())
                .as("never twice").isEqualTo(409);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("3500.00");

        var rows = ledger("payment_id", paymentId);
        assertThat(rows).extracting(r -> r.get("type"))
                .containsExactly("CLIENT_PAYMENT", "COACH_PAYOUT", "GYM_PAYOUT");
        assertThat(rows).allSatisfy(r -> assertThat(((Number) r.get("client_package_id")).longValue()).isEqualTo(pkg));
        assertThat(jdbc.queryForObject("SELECT sessions_remaining IS NULL FROM client_packages WHERE id = ?",
                Boolean.class, pkg)).as("time-based: usage is a separate lifecycle").isTrue();
    }

    @Test
    @DisplayName("membership: active at once, gym fee due at once, sent once, each movement in the ledger")
    void membershipPayoutImmediatelyEligible() {
        Long membership = buyMembership(new BigDecimal("2000.00"));

        assertThat(jdbc.queryForObject("SELECT settlement_status FROM client_memberships WHERE id = ?",
                String.class, membership)).isEqualTo("HELD");
        assertThat(get("/api/admin/payouts", admin).body()).contains("\"source\":\"MEMBERSHIP\"")
                .contains("\"payoutModel\":\"ON_PAYMENT\"");

        String url = "/api/admin/payouts/memberships/" + membership + "/send";
        assertThat(post(url, admin, null, "{}").status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("2000.00");
        assertThat(post(url, admin, null, "{}").status()).isEqualTo(409);

        assertThat(ledger("client_membership_id", membership)).extracting(r -> r.get("type"))
                .containsExactly("CLIENT_PAYMENT", "GYM_PAYOUT");
    }

    @Test
    @DisplayName("booking: the client's payment pays nobody until admin sends it")
    void bookingPaymentPaysNobodyByItself() {
        var session = fixtures.paidSessionFor(coachId, new BigDecimal("1000.00"), SettlementStatus.HELD,
                LocalTime.of(9, 0));

        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(get("/api/admin/payouts", admin).body()).contains("\"id\":" + session.paymentId())
                .contains("\"payoutModel\":\"ADMIN_DECIDES\"");
    }

    @Test
    @DisplayName("a cash purchase not yet confirmed is not active, and there is nothing to pay out")
    void unconfirmedCashIsNotActive() {
        Long coachPackage = fixtures.coachPackage(coachId, PACKAGE_PRICE, PackageDelivery.IN_PERSON);
        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(clientId), null,
                "{\"clientProfileId\":" + clientId + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"CASH\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        Long pkg = jdbc.queryForObject("SELECT id FROM client_packages WHERE client_profile_id = ?", Long.class, clientId);

        assertThat(jdbc.queryForObject("SELECT payment_confirmation_status FROM client_packages WHERE id = ?",
                String.class, pkg)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE client_package_id = ?", Long.class, pkg))
                .isZero();
        assertThat(ledger("client_package_id", pkg)).isEmpty();
        String row = get("/api/admin/finance/packages", admin).body();
        assertThat(row).contains("\"activationStatus\":\"AWAITING_PAYMENT\"")
                .contains("\"coachPayoutStatus\":\"AWAITING_PAYMENT\"");
    }

    @Test
    @DisplayName("a refund is its own ledger row, pointing at the original payment")
    void refundRecorded() {
        var session = fixtures.paidSessionFor(coachId, new BigDecimal("300.00"), SettlementStatus.HELD,
                LocalTime.of(9, 0));
        jdbc.update("UPDATE bookings SET status = 'NO_SHOW', no_show_at = now() WHERE id = ?", session.bookingId());

        var reply = post("/api/admin/bookings/" + session.bookingId() + "/refund", admin, null, "{}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);

        var refunds = jdbc.queryForList("SELECT * FROM financial_transactions WHERE payment_id = ? "
                + "AND type = 'CLIENT_REFUND'", session.paymentId());
        assertThat(refunds).hasSize(1);
        assertThat((BigDecimal) refunds.get(0).get("amount")).isEqualByComparingTo("300.00");
        assertThat(refunds.get(0).get("reason")).isEqualTo("ADMIN_REFUND");
        assertThat(refunds.get(0).get("initiated_by_user_id")).isNotNull();
        assertThat(post("/api/admin/bookings/" + session.bookingId() + "/refund", admin, null, "{}").status())
                .as("never twice").isEqualTo(409);
    }

    @Test
    @DisplayName("finance and payouts are admin-only: client, coach and gym get 403 and move nothing")
    void adminOnly() {
        Long pkg = buyPackage();
        Long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?", Long.class, pkg);
        for (String bearer : List.of(fixtures.tokenForClient(clientId), fixtures.tokenForCoach(coachId),
                fixtures.tokenForGymManager(gymId))) {
            assertThat(get("/api/admin/finance/transactions", bearer).status()).isEqualTo(403);
            assertThat(get("/api/admin/finance/summary", bearer).status()).isEqualTo(403);
            assertThat(post("/api/admin/payouts/payments/" + paymentId + "/send?share=COACH", bearer, null, "{}")
                    .status()).isEqualTo(403);
        }
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("the admin ledger filters by type, source and name, and the summary adds up")
    void ledgerFiltersAndSummary() {
        Long pkg = buyPackage();
        Long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?", Long.class, pkg);
        post("/api/admin/payouts/payments/" + paymentId + "/send?share=COACH", admin, null, "{}");

        HttpReply payouts = get("/api/admin/finance/transactions?type=COACH_PAYOUT&source=PACKAGE&sourceId=" + pkg, admin);
        assertThat(payouts.status()).as(payouts.body()).isEqualTo(200);
        assertThat(payouts.body()).contains("\"type\":\"COACH_PAYOUT\"").contains("\"amount\":3500.00")
                .contains("\"sourceLabel\":\"Package purchase #" + pkg + "\"").doesNotContain("GYM_PAYOUT");

        HttpReply trail = get("/api/admin/finance/sources/PACKAGE/" + pkg, admin);
        assertThat(trail.body()).contains("CLIENT_PAYMENT").contains("COACH_PAYOUT");

        HttpReply summary = get("/api/admin/finance/summary", admin);
        assertThat(summary.status()).isEqualTo(200);
        assertThat(summary.body()).contains("\"pendingPayouts\":1500.00");
        assertThat(get("/api/admin/finance/transactions?type=NOPE", admin).status()).isEqualTo(400);
    }
}
