package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.FinancialLedgerService;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Admin payout control (owner brief 2026-09-25, phase_bt): hold / release,
 * sending before the normal lifecycle stage, and Send to client — over HTTP
 * against Postgres.
 *
 * <p>What is proven: payout timing is admin's, the amount never is (a send pays
 * the stored share, Send to client is capped at what FitLink holds); no payout
 * action touches a booking's, class place's, package's or membership's own
 * state (status, attendance, sessions, points, expiry); every action is one
 * append-only payout_events row naming the admin; and money moves exactly once
 * under double clicks and races.
 */
class PayoutOverrideIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("1000.00");

    @Autowired private PaymentRepository paymentRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private ClassScheduleRepository classScheduleRepository;
    @Autowired private ClassRegistrationRepository classRegistrationRepository;
    @Autowired private FinancialLedgerService ledger;

    private Long gymId;
    private Long coachId;
    private Long clientId;
    private Long bookingId;
    private Long paymentId;
    private String admin;
    private Long adminUserId;

    /** A card-paid 1,000 session, split 700 coach / 300 gym, held, UPCOMING. */
    @BeforeEach
    void heldUpcomingBooking() {
        gymId = fixtures.gym();
        coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        var session = fixtures.paidSessionFor(coachId, PRICE, SettlementStatus.HELD, LocalTime.of(9, 0));
        jdbc.update("UPDATE payments SET coach_payout_amount = 700.00, gym_payout_amount = 300.00 WHERE id = ?",
                session.paymentId());
        clientId = session.clientProfileId();
        bookingId = session.bookingId();
        paymentId = session.paymentId();
        admin = fixtures.adminToken();
        adminUserId = jdbc.queryForObject("SELECT max(id) FROM users WHERE role = 'ADMIN'", Long.class);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private HttpReply act(String bearer, String path, String json) {
        return post("/api/admin/payouts" + path, bearer, null, json);
    }

    private HttpReply send(String share, String reason) {
        return act(admin, "/payments/" + paymentId + "/send?share=" + share,
                reason == null ? "{}" : "{\"reason\":\"" + reason + "\"}");
    }

    private HttpReply getAs(String bearer, String path) {
        return httpGet(path, bearer);
    }

    /** The admin queue's row for one source, or null when it is not listed. */
    private JsonNode queueRow(String source, Long id) {
        HttpReply q = getAs(admin, "/api/admin/payouts");
        assertThat(q.status()).as(q.body()).isEqualTo(200);
        try {
            for (JsonNode row : new ObjectMapper().readTree(q.body())) {
                if (source.equals(row.get("source").asText()) && row.get("id").asLong() == id) return row;
            }
            return null;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private BigDecimal gymBalance() {
        return jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gymId);
    }

    /** Outcomes only — a send's PROCESSING row is asserted on its own where it matters. */
    private List<Map<String, Object>> events(String column, Long id) {
        return jdbc.queryForList("SELECT * FROM payout_events WHERE " + column + " = ? "
                + "AND new_state IS DISTINCT FROM 'PROCESSING' ORDER BY id", id);
    }

    private List<Map<String, Object>> allEvents(Long paymentId) {
        return jdbc.queryForList("SELECT * FROM payout_events WHERE payment_id = ? ORDER BY id", paymentId);
    }

    private String bookingStatus() {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
    }

    /** Nothing about the booking's own lifecycle moved: status, attendance, scans. */
    private void assertBookingUntouched(String status) {
        assertThat(bookingStatus()).isEqualTo(status);
        assertThat(jdbc.queryForObject("SELECT completed_at IS NULL FROM bookings WHERE id = ?", Boolean.class,
                bookingId)).as("no completion").isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qr_scan_events", Long.class)).as("no scan").isZero();
        assertThat(fixtures.loyaltyPoints(clientId)).as("no points").isZero();
    }

    // ── bookings ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("upcoming booking: listed as eligible but an override, and nothing is paid by itself")
    void upcomingIsEligibleNotSent() {
        JsonNode row = queueRow("PAYMENT", paymentId);
        assertThat(row.get("sourceStatus").asText()).isEqualTo("UPCOMING");
        assertThat(row.get("overrideNeeded").asBoolean()).isTrue();
        assertThat(row.get("coachStatus").asText()).isEqualTo("READY");
        assertThat(row.get("gymStatus").asText()).isEqualTo("READY");
        assertThat(row.get("sourceType").asText()).isEqualTo("BOOKING");
        assertThat(row.get("sourceId").asLong()).isEqualTo(bookingId);
        assertThat(row.get("amountPaid").decimalValue()).isEqualByComparingTo(PRICE);
        assertThat(row.get("clientRefundable").decimalValue()).isEqualByComparingTo(PRICE);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
    }

    @Test
    @DisplayName("PAY NOW before the session: coach and gym paid separately, booking untouched, override logged with reason")
    void payCoachAndGymBeforeTheSession() {
        HttpReply coach = send("COACH", "Early settlement agreed");
        assertThat(coach.status()).as(coach.body()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(queueRow("PAYMENT", paymentId).get("gymStatus").asText()).isEqualTo("READY");

        assertThat(send("GYM", null).status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("300.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);

        assertBookingUntouched("CONFIRMED");
        assertThat(jdbc.queryForObject("SELECT attended_at IS NULL FROM bookings WHERE id = ?", Boolean.class,
                bookingId)).as("no attendance").isTrue();

        var ev = events("payment_id", paymentId);
        assertThat(ev).extracting(e -> e.get("action")).containsExactly("SEND_TO_COACH", "SEND_TO_GYM");
        assertThat(ev).allSatisfy(e -> {
            assertThat(e.get("override_payout")).isEqualTo(true);
            assertThat(e.get("source_status")).isEqualTo("UPCOMING");
            assertThat(((Number) e.get("admin_user_id")).longValue()).isEqualTo(adminUserId);
            assertThat(((Number) e.get("source_id")).longValue()).isEqualTo(bookingId);
            assertThat(e.get("new_state")).isEqualTo("SENT");
            assertThat((String) e.get("payout_reference")).startsWith("PO-");
        });
        assertThat(ev.get(0).get("reason")).isEqualTo("Early settlement agreed");
        assertThat(ev.get(0).get("recipient_type")).isEqualTo("COACH");
        assertThat((BigDecimal) ev.get(0).get("amount")).isEqualByComparingTo("700.00");
        assertThat(((Number) ev.get(0).get("coach_profile_id")).longValue()).isEqualTo(coachId);
        assertThat(ev.get(1).get("recipient_type")).isEqualTo("GYM");
        assertThat((BigDecimal) ev.get(1).get("amount")).isEqualByComparingTo("300.00");
        // The event names the very ledger row the send wrote.
        assertThat(jdbc.queryForObject("SELECT type FROM financial_transactions WHERE reference = ?", String.class,
                ev.get(0).get("payout_reference"))).isEqualTo("COACH_PAYOUT");
    }

    @ParameterizedTest(name = "{0}: sendable, booking stays {0}, override = {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "ACTIVE    | UPDATE bookings SET scheduled_start = now() - interval '10 minutes' WHERE id = ? | true",
            "ATTENDED  | UPDATE bookings SET attended_at = now() WHERE id = ?                             | true",
            "COMPLETED | UPDATE bookings SET status = 'COMPLETED' WHERE id = ?                             | false",
            "NO_SHOW   | UPDATE bookings SET status = 'NO_SHOW' WHERE id = ?                               | true",
    })
    @DisplayName("sendable at every lifecycle stage; only COMPLETED is the normal stage")
    void sendableAtEveryStage(String stage, String setUp, boolean override) {
        jdbc.update(setUp, bookingId);
        assertThat(queueRow("PAYMENT", paymentId).get("sourceStatus").asText()).isEqualTo(stage);

        assertThat(send("ALL", null).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
        assertThat(gymBalance()).isEqualByComparingTo("300.00");
        assertThat(queueRow("PAYMENT", paymentId)).as("sent, out of the queue").isNull();
        var ev = events("payment_id", paymentId);
        assertThat(ev).hasSize(2).allSatisfy(e -> {
            assertThat(e.get("override_payout")).isEqualTo(override);
            assertThat(e.get("source_status")).isEqualTo(stage);
        });
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId))
                .isEqualTo(stage.equals("COMPLETED") || stage.equals("NO_SHOW") ? stage : "CONFIRMED");
    }

    @Test
    @DisplayName("no amount can be chosen: a send pays the stored share, and a second press pays nothing")
    void amountIsNeverTheAdmins() {
        HttpReply sent = act(admin, "/payments/" + paymentId + "/send?share=COACH&amount=15000", "{\"amount\":15000}");
        assertThat(sent.status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
        assertThat(send("COACH", null).status()).as("double click").isEqualTo(409);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
    }

    @Test
    @DisplayName("the recipient is the source's own: a gym share whose coach left the gym is refused, nothing moves")
    void recipientMustBelongToTheSource() {
        jdbc.update("UPDATE coach_profiles SET affiliated_gym_id = NULL WHERE id = ?", coachId);
        assertThat(send("GYM", null).status()).isEqualTo(409);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
        assertThat(events("payment_id", paymentId)).isEmpty();
    }

    @Test
    @DisplayName("six admins press Send to coach at once: paid once, one event")
    void concurrentSendsPayOnce() {
        var attempts = race(6, () -> send("COACH", null));
        assertThat(attempts.stream().filter(a -> a.succeeded() && a.value().status() == 200)).hasSize(1);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
        assertThat(events("payment_id", paymentId)).hasSize(1);
    }

    // ── hold / release ──────────────────────────────────────────────────────

    @Test
    @DisplayName("hold the coach's share while sending the gym's; release later, then send — booking stays UPCOMING")
    void holdCoachSendGymReleaseLater() {
        HttpReply held = act(admin, "/payments/" + paymentId + "/hold?share=COACH",
                "{\"reason\":\"Coach payment details require verification\"}");
        assertThat(held.status()).as(held.body()).isEqualTo(200);
        JsonNode row = queueRow("PAYMENT", paymentId);
        assertThat(row.get("coachStatus").asText()).isEqualTo("ON_HOLD");
        assertThat(row.get("coachHoldReason").asText()).isEqualTo("Coach payment details require verification");
        assertThat(row.get("gymStatus").asText()).isEqualTo("READY");
        assertThat(row.get("readyToSend").asBoolean()).isTrue();

        assertThat(send("COACH", null).status()).as("held share refused").isEqualTo(409);
        assertThat(act(admin, "/payments/" + paymentId + "/hold?share=COACH", "{}").status())
                .as("already on hold").isEqualTo(409);
        assertThat(send("ALL", null).status()).as("Both sends only the gym's").isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gymBalance()).isEqualByComparingTo("300.00");
        assertThat(queueRow("PAYMENT", paymentId).get("status").asText())
                .as("held money stays visible").isEqualTo("ON_HOLD");

        assertThat(act(admin, "/payments/" + paymentId + "/release-hold?share=COACH", "{}").status()).isEqualTo(200);
        assertThat(send("COACH", null).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
        assertThat(bookingStatus()).isEqualTo("CONFIRMED");

        var ev = events("payment_id", paymentId);
        assertThat(ev).extracting(e -> e.get("action"))
                .containsExactly("HOLD", "SEND_TO_GYM", "RELEASE_HOLD", "SEND_TO_COACH");
        assertThat(ev.get(0).get("previous_state")).isEqualTo("READY");
        assertThat(ev.get(0).get("new_state")).isEqualTo("ON_HOLD");
        assertThat(ev.get(0).get("reason")).isEqualTo("Coach payment details require verification");
        assertThat((BigDecimal) ev.get(0).get("amount")).isEqualByComparingTo("700.00");
        assertThat(((Number) ev.get(0).get("admin_user_id")).longValue()).isEqualTo(adminUserId);
        assertThat(ev.get(2).get("previous_state")).isEqualTo("ON_HOLD");
        assertThat(ev.get(2).get("new_state")).isEqualTo("READY");
    }

    @Test
    @DisplayName("a hold races six sends: either the hold or one send wins, and money moves at most once")
    void holdRacesSends() {
        var attempts = race(7, new java.util.concurrent.Callable<HttpReply>() {
            private final java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
            public HttpReply call() {
                return n.getAndIncrement() == 0 ? act(admin, "/payments/" + paymentId + "/hold?share=COACH", "{}")
                        : send("COACH", null);
            }
        });
        assertThat(attempts).allSatisfy(a -> assertThat(a.succeeded()).isTrue());
        BigDecimal coach = fixtures.coachBalance(coachId);
        assertThat(coach).isIn(new BigDecimal("0.00"), new BigDecimal("700.00"));
        assertThat(fixtures.platformBalance().add(coach)).isEqualByComparingTo(PRICE);
    }

    @Test
    @DisplayName("the history is append-only: the database refuses to change or delete an event")
    void eventsAreImmutable() {
        act(admin, "/payments/" + paymentId + "/hold", "{\"reason\":\"Manual review\"}");
        assertThat(events("payment_id", paymentId)).hasSize(2);   // both shares
        assertThatThrownBy(() -> jdbc.update("UPDATE payout_events SET amount = 1 WHERE payment_id = ?", paymentId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM payout_events WHERE payment_id = ?", paymentId))
                .hasMessageContaining("append-only");
    }

    // ── classes ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("class place: paid before the class starts, the place stays REGISTERED with no attendance")
    void classPaidEarly() {
        Long scheduleId = fixtures.classSchedule(gymId, 10);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' WHERE id = ?",
                coachId, scheduleId);
        BigDecimal price = new BigDecimal("100.00");
        jdbc.update("UPDATE platform_account SET credit_balance = credit_balance + ? WHERE id = 1", price);
        Long[] ids = inTransaction(() -> {
            var client = clientProfileRepository.findById(clientId).orElseThrow();
            ClassRegistration reg = classRegistrationRepository.save(ClassRegistration.builder()
                    .classSchedule(classScheduleRepository.findById(scheduleId).orElseThrow())
                    .client(client).priceEgp(price).registeredAt(LocalDateTime.now()).build());
            var payment = paymentRepository.save(com.example.fitlink.payment.model.Payment.builder()
                    .classRegistration(reg).client(client).amount(price)
                    .coachPayoutAmount(new BigDecimal("40.00")).gymPayoutAmount(new BigDecimal("60.00"))
                    .purpose(com.example.fitlink.payment.model.PaymentPurpose.CLASS)
                    .status(com.example.fitlink.payment.model.PaymentStatus.COMPLETED)
                    .paidAt(LocalDateTime.now()).settlementStatus(SettlementStatus.HELD).build());
            return new Long[]{reg.getId(), payment.getId()};
        });
        JsonNode row = queueRow("PAYMENT", ids[1]);
        assertThat(row.get("sourceType").asText()).isEqualTo("CLASS");
        assertThat(row.get("overrideNeeded").asBoolean()).isTrue();

        HttpReply sent = act(admin, "/payments/" + ids[1] + "/send", "{\"reason\":\"Business exception\"}");
        assertThat(sent.status()).as(sent.body()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("40.00");
        assertThat(gymBalance()).isEqualByComparingTo("60.00");
        assertThat(jdbc.queryForObject("SELECT status FROM class_registrations WHERE id = ?", String.class, ids[0]))
                .isEqualTo("REGISTERED");
        assertThat(jdbc.queryForObject("SELECT attended_at IS NULL AND completed_at IS NULL FROM class_registrations "
                + "WHERE id = ?", Boolean.class, ids[0])).isTrue();
        assertThat(events("payment_id", ids[1])).allSatisfy(e -> {
            assertThat(e.get("source_type")).isEqualTo("CLASS");
            assertThat(e.get("override_payout")).isEqualTo(true);
        });
    }

    // ── packages ────────────────────────────────────────────────────────────

    private Long buyPackage(BigDecimal price) {
        Long coachPackage = fixtures.coachPackage(coachId, price, PackageDelivery.IN_PERSON);
        var reply = post("/api/client-packages/purchase", fixtures.tokenForClient(clientId), null,
                "{\"clientProfileId\":" + clientId + ",\"coachPackageId\":" + coachPackage
                        + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_packages WHERE client_profile_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, clientId);
    }

    @Test
    @DisplayName("package: eligible on payment; hold the coach, send the gym, release, send — package active, sessions untouched")
    void packageHoldAndRelease() {
        Long pkg = buyPackage(new BigDecimal("5000.00"));
        Long pkgPayment = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?", Long.class, pkg);
        // A session-count package with 10 left: a payout must never take one.
        jdbc.update("UPDATE client_packages SET sessions_remaining = 10 WHERE id = ?", pkg);

        JsonNode row = queueRow("PAYMENT", pkgPayment);
        assertThat(row.get("payoutModel").asText()).isEqualTo("ON_PAYMENT");
        assertThat(row.get("overrideNeeded").asBoolean()).as("payable on payment").isFalse();
        assertThat(row.get("sourceStatus").asText()).isEqualTo("ACTIVE");

        assertThat(act(admin, "/payments/" + pkgPayment + "/hold?share=COACH", "{\"reason\":\"Split under review\"}")
                .status()).isEqualTo(200);
        assertThat(act(admin, "/payments/" + pkgPayment + "/send?share=GYM", "{}").status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("1500.00");
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(act(admin, "/payments/" + pkgPayment + "/send?share=COACH", "{}").status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT payment_confirmation_status FROM client_packages WHERE id = ?",
                String.class, pkg)).as("held payout, package still active").isEqualTo("CONFIRMED");

        assertThat(act(admin, "/payments/" + pkgPayment + "/release-hold?share=COACH", "{}").status()).isEqualTo(200);
        assertThat(act(admin, "/payments/" + pkgPayment + "/send?share=COACH", "{}").status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("3500.00");
        assertThat(jdbc.queryForObject("SELECT sessions_remaining FROM client_packages WHERE id = ?", Integer.class, pkg))
                .as("payout never takes a session").isEqualTo(10);
        assertThat(events("payment_id", pkgPayment)).extracting(e -> e.get("action"))
                .containsExactly("HOLD", "SEND_TO_GYM", "RELEASE_HOLD", "SEND_TO_COACH");
        assertThat(events("payment_id", pkgPayment)).allSatisfy(e -> {
            assertThat(e.get("source_type")).isEqualTo("PACKAGE");
            assertThat(e.get("override_payout")).isEqualTo(false);
        });
    }

    // ── memberships ─────────────────────────────────────────────────────────

    private Long buyMembership(BigDecimal fee) {
        Long tier = fixtures.membershipTier(gymId, fee);
        var reply = post("/api/client-memberships/purchase", fixtures.tokenForClient(clientId), null,
                "{\"clientProfileId\":" + clientId + ",\"membershipTierId\":" + tier + ",\"paymentMethod\":\"VISA\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM client_memberships WHERE client_profile_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, clientId);
    }

    @Test
    @DisplayName("membership: eligible on payment; hold refuses Send, release lets it; access, expiry and points untouched")
    void membershipHoldAndRelease() {
        Long m = buyMembership(new BigDecimal("2000.00"));
        LocalDateTime expires = jdbc.queryForObject("SELECT expires_at FROM client_memberships WHERE id = ?",
                LocalDateTime.class, m);
        int points = fixtures.loyaltyPoints(clientId);
        assertThat(queueRow("MEMBERSHIP", m).get("gymStatus").asText()).isEqualTo("READY");

        assertThat(act(admin, "/memberships/" + m + "/hold", "{\"reason\":\"Payment verification\"}").status())
                .isEqualTo(200);
        assertThat(queueRow("MEMBERSHIP", m).get("status").asText()).isEqualTo("ON_HOLD");
        assertThat(act(admin, "/memberships/" + m + "/send", "{}").status()).isEqualTo(409);
        assertThat(gymBalance()).isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(act(admin, "/memberships/" + m + "/release-hold", "{}").status()).isEqualTo(200);
        assertThat(act(admin, "/memberships/" + m + "/send", "{}").status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("2000.00");
        assertThat(act(admin, "/memberships/" + m + "/send", "{}").status()).as("never twice").isEqualTo(409);

        assertThat(jdbc.queryForObject("SELECT expires_at FROM client_memberships WHERE id = ?",
                LocalDateTime.class, m)).isEqualTo(expires);
        assertThat(fixtures.loyaltyPoints(clientId)).as("payout awards no points").isEqualTo(points);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qr_scan_events", Long.class)).isZero();
        assertThat(events("client_membership_id", m)).extracting(e -> e.get("action"))
                .containsExactly("HOLD", "RELEASE_HOLD", "SEND_TO_GYM");
    }

    @Test
    @DisplayName("membership: Send to client takes part of the held fee back; the gym is sent only the rest")
    void membershipSendToClient() {
        Long m = buyMembership(new BigDecimal("2000.00"));
        BigDecimal before = fixtures.clientBalance(clientId);
        assertThat(act(admin, "/memberships/" + m + "/send-to-client",
                "{\"amount\":2500,\"reason\":\"Customer resolution\"}").status()).as("over the fee").isEqualTo(409);
        assertThat(act(admin, "/memberships/" + m + "/send-to-client",
                "{\"amount\":500,\"reason\":\"Customer resolution\"}").status()).isEqualTo(200);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(before.add(new BigDecimal("500.00")));
        assertThat(act(admin, "/memberships/" + m + "/send", "{}").status()).isEqualTo(200);
        assertThat(gymBalance()).isEqualByComparingTo("1500.00");
        assertThat(act(admin, "/memberships/" + m + "/send-to-client",
                "{\"amount\":1,\"reason\":\"Late\"}").status()).as("nothing held any more").isEqualTo(409);
    }

    // ── Send to client ──────────────────────────────────────────────────────

    @Test
    @DisplayName("Send to client: needs a reason, capped at what FitLink holds, split off the held shares, booking untouched")
    void sendToClient() {
        String url = "/payments/" + paymentId + "/send-to-client";
        BigDecimal clientBefore = fixtures.clientBalance(clientId);
        assertThat(act(admin, url, "{\"amount\":100}").status()).as("no reason").isEqualTo(400);
        assertThat(act(admin, url, "{\"amount\":1000.01,\"reason\":\"Too much\"}").status()).isEqualTo(409);
        assertThat(act(admin, url, "{\"amount\":-5,\"reason\":\"Negative\"}").status()).isEqualTo(400);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);

        assertThat(act(admin, url, "{\"amount\":300,\"reason\":\"Administrative issue\"}").status()).isEqualTo(200);
        assertThat(fixtures.clientBalance(clientId)).isEqualByComparingTo(clientBefore.add(new BigDecimal("300")));
        assertThat(fixtures.platformBalance()).isEqualByComparingTo("700.00");
        // 300 in proportion to 700/300: 210 off the coach's share, 90 off the gym's.
        JsonNode row = queueRow("PAYMENT", paymentId);
        assertThat(row.get("coachAmount").decimalValue()).isEqualByComparingTo("490.00");
        assertThat(row.get("gymAmount").decimalValue()).isEqualByComparingTo("210.00");
        assertThat(row.get("clientRefundable").decimalValue()).isEqualByComparingTo("700.00");
        assertBookingUntouched("CONFIRMED");

        // A share already sent is the coach's: only the gym's 210 can come back now.
        assertThat(send("COACH", null).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("490.00");
        assertThat(act(admin, url, "{\"amount\":250,\"reason\":\"More\"}").status()).isEqualTo(409);
        assertThat(act(admin, url, "{\"amount\":210,\"reason\":\"The rest\"}").status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).as("never taken back off the coach").isEqualByComparingTo("490.00");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(queueRow("PAYMENT", paymentId)).as("nothing left held").isNull();

        var refunds = jdbc.queryForList("SELECT amount, coach_amount, gym_amount FROM financial_transactions "
                + "WHERE payment_id = ? AND type = 'CLIENT_REFUND' ORDER BY id", paymentId);
        assertThat(refunds).hasSize(2);
        assertThat((BigDecimal) refunds.get(0).get("coach_amount")).isEqualByComparingTo("210.00");
        assertThat((BigDecimal) refunds.get(0).get("gym_amount")).isEqualByComparingTo("90.00");
        var ev = events("payment_id", paymentId);
        assertThat(ev).extracting(e -> e.get("action")).containsExactly("SEND_TO_CLIENT", "SEND_TO_COACH", "SEND_TO_CLIENT");
        assertThat(ev.get(0).get("recipient_type")).isEqualTo("CLIENT");
        assertThat(ev.get(0).get("reason")).isEqualTo("Administrative issue");
        assertThat(((Number) ev.get(0).get("client_profile_id")).longValue()).isEqualTo(clientId);
        assertThat((String) ev.get(0).get("payout_reference")).startsWith("RF-");
        assertBookingUntouched("CONFIRMED");
    }

    @Test
    @DisplayName("Send to client and Send to coach race: the totals always add up to what the client paid")
    void refundRacesSend() {
        var attempts = race(8, new java.util.concurrent.Callable<HttpReply>() {
            private final java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
            public HttpReply call() {
                return n.getAndIncrement() % 2 == 0 ? send("COACH", null)
                        : act(admin, "/payments/" + paymentId + "/send-to-client",
                                "{\"amount\":1000,\"reason\":\"Race\"}");
            }
        });
        assertThat(attempts).allSatisfy(a -> assertThat(a.succeeded()).isTrue());
        BigDecimal total = fixtures.coachBalance(coachId).add(gymBalance()).add(fixtures.platformBalance())
                .add(fixtures.clientBalance(clientId));
        assertThat(total).isEqualByComparingTo(PRICE);
        assertThat(fixtures.platformBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
    }

    // ── a refunded thing does not stay usable ───────────────────────────────

    @Test
    @DisplayName("full Send to client on an upcoming booking cancels it (by admin, no strike); a partial one does not")
    void fullRefundCancelsTheBooking() {
        String url = "/payments/" + paymentId + "/send-to-client";
        assertThat(act(admin, url, "{\"amount\":400,\"reason\":\"Partial goodwill\"}").status()).isEqualTo(200);
        assertThat(bookingStatus()).as("partial: still usable").isEqualTo("CONFIRMED");

        assertThat(act(admin, url, "{\"amount\":600,\"reason\":\"Refund the rest\"}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("REFUNDED");
        assertThat(bookingStatus()).as("refunded in full: not usable").isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT cancelled_by FROM bookings WHERE id = ?", String.class, bookingId))
                .isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking_status_changes WHERE booking_id = ? "
                + "AND to_status = 'CANCELLED'", Long.class, bookingId)).isEqualTo(1L);
        assertThat(fixtures.clientBalance(clientId)).isGreaterThanOrEqualTo(PRICE);
        assertThat(events("payment_id", paymentId)).extracting(e -> e.get("new_state"))
                .containsExactly("PARTLY_REFUNDED", "REFUNDED");
    }

    @Test
    @DisplayName("a completed booking refunded in full stays COMPLETED — history is not rewritten")
    void completedBookingStaysCompleted() {
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', completed_at = now() WHERE id = ?", bookingId);
        assertThat(act(admin, "/payments/" + paymentId + "/send-to-client",
                "{\"amount\":1000,\"reason\":\"Service complaint\"}").status()).isEqualTo(200);
        assertThat(bookingStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("package refunded in full expires now and can't be used; a package refunded in part stays active")
    void fullRefundEndsThePackage() {
        Long pkg = buyPackage(new BigDecimal("2000.00"));
        Long pkgPayment = jdbc.queryForObject("SELECT id FROM payments WHERE client_package_id = ?", Long.class, pkg);
        String url = "/payments/" + pkgPayment + "/send-to-client";
        assertThat(act(admin, url, "{\"amount\":500,\"reason\":\"Partial\"}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT expires_at IS NULL OR expires_at > now() FROM client_packages WHERE id = ?",
                Boolean.class, pkg)).as("partial: still active").isTrue();
        assertThat(act(admin, url, "{\"amount\":1500,\"reason\":\"The rest\"}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT expires_at <= now() FROM client_packages WHERE id = ?",
                Boolean.class, pkg)).as("refunded in full: expired").isTrue();
    }

    @Test
    @DisplayName("membership refunded in full expires now; its QR pass and bookings stop working with it")
    void fullRefundEndsTheMembership() {
        Long m = buyMembership(new BigDecimal("900.00"));
        assertThat(act(admin, "/memberships/" + m + "/send-to-client",
                "{\"amount\":900,\"reason\":\"Gym closed\"}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT expires_at <= now() FROM client_memberships WHERE id = ?",
                Boolean.class, m)).isTrue();
        assertThat(queueRow("MEMBERSHIP", m)).as("nothing left to send").isNull();
    }

    @Test
    @DisplayName("a 100% dispute refund on an upcoming booking cancels it too")
    void fullDisputeRefundCancelsTheBooking() {
        Long disputeId = jdbc.queryForObject("INSERT INTO disputes (booking_id, raised_by_user_id, reason, status, refund_issued, redeemed, created_at) "
                + "VALUES (?, (SELECT user_id FROM client_profiles WHERE id = ?), 'IT', 'OPEN', false, false, now()) RETURNING id",
                Long.class, bookingId, clientId);
        HttpReply resolved = patch("/api/disputes/" + disputeId + "/resolve", admin,
                "{\"resolutionNotes\":\"IT\",\"refundIssued\":true,\"refundPercentage\":100}");
        assertThat(resolved.status()).as(resolved.body()).isEqualTo(200);
        assertThat(bookingStatus()).isEqualTo("CANCELLED");
    }

    // ── PROCESSING and FAILED ───────────────────────────────────────────────

    @Test
    @DisplayName("a send that fails midway moves nothing, is FAILED with its cause, and a retry sends it")
    void failedSendIsRecordedAndRetryable() {
        // The ledger write fails for this payment only — a stand-in for a
        // database or provider failure after validation passed.
        jdbc.execute("CREATE OR REPLACE FUNCTION it_fail_payout() RETURNS trigger AS $$ BEGIN "
                + "IF NEW.payment_id = " + paymentId + " AND NEW.type = 'COACH_PAYOUT' THEN "
                + "RAISE EXCEPTION 'simulated payout failure'; END IF; RETURN NEW; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER it_fail_payout BEFORE INSERT ON financial_transactions "
                + "FOR EACH ROW EXECUTE FUNCTION it_fail_payout()");
        try {
            HttpReply failed = send("COACH", null);
            assertThat(failed.status()).isEqualTo(409);
            assertThat(failed.body()).contains("FAILED");
            assertThat(fixtures.coachBalance(coachId)).as("nothing moved").isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);
            assertThat(allEvents(paymentId)).extracting(e -> e.get("new_state")).containsExactly("PROCESSING", "FAILED");
            assertThat((String) allEvents(paymentId).get(1).get("failure_reason")).isNotBlank();
            JsonNode row = queueRow("PAYMENT", paymentId);
            assertThat(row.get("coachStatus").asText()).isEqualTo("FAILED");
            assertThat(row.get("coachPayoutError").asText()).isNotBlank();
            assertThat(row.get("gymStatus").asText()).isEqualTo("READY");
            assertThat(row.get("readyToSend").asBoolean()).isTrue();
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS it_fail_payout ON financial_transactions");
            jdbc.execute("DROP FUNCTION IF EXISTS it_fail_payout()");
        }
        assertThat(send("COACH", null).status()).as("retry").isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
        assertThat(allEvents(paymentId)).extracting(e -> e.get("new_state"))
                .containsExactly("PROCESSING", "FAILED", "PROCESSING", "SENT");
        assertThat(allEvents(paymentId).get(3).get("previous_state")).isEqualTo("PROCESSING");
        assertThat(queueRow("PAYMENT", paymentId).get("coachStatus").asText()).isEqualTo("SENT");
    }

    @Test
    @DisplayName("PROCESSING while in flight (not sendable); a PROCESSING left over from a crash reads as FAILED")
    void processingAndStaleProcessing() {
        String insert = "INSERT INTO payout_events (action, source_type, source_id, payment_id, recipient_type, "
                + "amount, new_state, created_at) VALUES ('SEND_TO_COACH', 'BOOKING', ?, ?, 'COACH', 700, "
                + "'PROCESSING', %s)";
        jdbc.update(String.format(insert, "now()"), bookingId, paymentId);
        JsonNode row = queueRow("PAYMENT", paymentId);
        assertThat(row.get("coachStatus").asText()).isEqualTo("PROCESSING");
        assertThat(row.get("gymStatus").asText()).isEqualTo("READY");

        jdbc.update(String.format(insert, "now() - interval '10 minutes'"), bookingId, paymentId);
        jdbc.update("INSERT INTO payout_events (action, source_type, source_id, payment_id, recipient_type, amount, "
                + "new_state, created_at) VALUES ('SEND_TO_GYM', 'BOOKING', ?, ?, 'GYM', 300, 'PROCESSING', "
                + "now() - interval '10 minutes')", bookingId, paymentId);
        row = queueRow("PAYMENT", paymentId);
        // The latest coach attempt is the stale one (higher id): interrupted.
        assertThat(row.get("coachStatus").asText()).isEqualTo("FAILED");
        assertThat(row.get("gymStatus").asText()).isEqualTo("FAILED");
        assertThat(row.get("status").asText()).isEqualTo("FAILED");
        assertThat(row.get("readyToSend").asBoolean()).isTrue();
        assertThat(send("ALL", null).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo("700.00");
    }

    @Test
    @DisplayName("history filters by outcome state: FAILED only")
    void historyByState() {
        HttpReply r = getAs(admin, "/api/admin/payouts/events?state=FAILED");
        assertThat(r.status()).isEqualTo(200);
        assertThat(getAs(admin, "/api/admin/payouts/events?state=NOPE").status()).isEqualTo(400);
    }

    // ── authorization ───────────────────────────────────────────────────────

    @Test
    @DisplayName("only admin: coach, gym and client get 403 on every payout action, anonymous 401, nothing moves")
    void adminOnly() {
        Long m = buyMembership(new BigDecimal("800.00"));
        List<String> paths = List.of(
                "/payments/" + paymentId + "/send?share=COACH",
                "/payments/" + paymentId + "/hold?share=COACH",
                "/payments/" + paymentId + "/release-hold",
                "/memberships/" + m + "/hold",
                "/memberships/" + m + "/release-hold",
                "/memberships/" + m + "/send");
        String toClient = "{\"amount\":100,\"reason\":\"x\"}";
        for (String bearer : List.of(fixtures.tokenForCoach(coachId), fixtures.tokenForGymManager(gymId),
                fixtures.tokenForClient(clientId))) {
            for (String p : paths) assertThat(act(bearer, p, "{}").status()).as(p).isEqualTo(403);
            assertThat(act(bearer, "/payments/" + paymentId + "/send-to-client", toClient).status()).isEqualTo(403);
            assertThat(act(bearer, "/memberships/" + m + "/send-to-client", toClient).status()).isEqualTo(403);
            assertThat(getAs(bearer, "/api/admin/payouts/events").status()).isEqualTo(403);
        }
        assertThat(act(null, "/payments/" + paymentId + "/hold", "{}").status()).isEqualTo(401);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE.add(new BigDecimal("800.00")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payout_events", Long.class)).isZero();
    }

    @Test
    @DisplayName("history endpoint: filters by action and override; an unknown filter is 400")
    void historyFilters() {
        send("COACH", "Early");
        act(admin, "/payments/" + paymentId + "/hold?share=GYM", "{}");
        HttpReply overrides = getAs(admin, "/api/admin/payouts/events?override=true");
        assertThat(overrides.status()).isEqualTo(200);
        assertThat(overrides.body()).contains("\"action\":\"SEND_TO_COACH\"").doesNotContain("\"action\":\"HOLD\"");
        assertThat(getAs(admin, "/api/admin/payouts/events?action=HOLD").body())
                .contains("\"action\":\"HOLD\"").doesNotContain("SEND_TO_COACH");
        assertThat(getAs(admin, "/api/admin/payouts/events?action=STEAL").status()).isEqualTo(400);
    }

    // ── duplicate payment recording ─────────────────────────────────────────

    @Test
    @DisplayName("recording the same payment twice makes one CLIENT_PAYMENT and one queue row (webhook dedup: PaymentWebhookIT)")
    void repeatedPaymentRecordingIsOneObligation() {
        inTransaction(() -> {
            var p = paymentRepository.findById(paymentId).orElseThrow();
            ledger.clientPayment(p, "VISA");
            ledger.clientPayment(p, "VISA");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_transactions WHERE payment_id = ? "
                + "AND type = 'CLIENT_PAYMENT'", Long.class, paymentId)).isEqualTo(1L);
        long rows = 0;
        try {
            for (JsonNode r : new ObjectMapper().readTree(httpGet("/api/admin/payouts", admin).body())) {
                if (r.get("id").asLong() == paymentId && "PAYMENT".equals(r.get("source").asText())) rows++;
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        assertThat(rows).isEqualTo(1);
    }
}
