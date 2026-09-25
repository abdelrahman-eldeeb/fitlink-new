package com.example.fitlink.it;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.schedule.service.ClassNoCoachCancellationScheduler;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner decisions 2026-09-20, on top of {@link NeedsNewCoachWaitlistIT}: a
 * class taken off a suspended coach is <b>listed</b>, marked "coach being
 * replaced", and if it still has no coach two hours before it starts it is
 * <b>cancelled automatically</b>.
 *
 * <ul>
 *   <li>Listed in the client class feed and the gym's timetable with
 *       {@code needsNewCoach}; registration refused, waitlist open.</li>
 *   <li>The job cancels it at start − 2h, not a minute before; a class
 *       reassigned in time is left alone; one flagged with less than 2h to go
 *       is cancelled on the next run, even after it started, but not after it
 *       ended. Since 2026-09-24 a class scheduled with no coach is cancelled
 *       the same way (ClassWithoutCoachCancelledIT).</li>
 *   <li>Cancelled: deactivated, places cancelled (nothing refunded yet),
 *       waitlist closed, clients, waitlist and gym told, promo uses given
 *       back — and no money moves: card and credit payments stay HELD and
 *       cannot be sent, scanned or not.</li>
 *   <li>It can never be given a coach again.</li>
 *   <li>Admin's "Classes cancelled for no coach" queue refunds one place or
 *       all, into My Credit out of escrow, exactly once however often it is
 *       pressed, and never alongside a Send.</li>
 * </ul>
 *
 * <p>The job is driven with an explicit clock ({@code cancelDue(now)}) against
 * the fixture class a month out at 10:00–11:00, so no test depends on the time
 * of day it runs.
 */
class ClassCancelledForNoCoachIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("100.00");

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private ClassNoCoachCancellationScheduler job;

    private Long gym, coach, classId;
    private LocalDate day;

    @BeforeEach
    void classTaughtByAffiliatedCoach() {
        gym = fixtures.gym();
        coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        classId = fixtures.classSchedule(gym, 5);
        jdbc.update("UPDATE class_schedules SET coach_profile_id = ?, coach_assignment_status = 'ACCEPTED' "
                + "WHERE id = ?", coach, classId);
        day = jdbc.queryForObject("SELECT class_date FROM class_schedules WHERE id = ?", LocalDate.class, classId);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    /** The fixture class runs 10:00–11:00 on {@link #day}. */
    private LocalDateTime at(int hour, int minute) {
        return day.atTime(LocalTime.of(hour, minute));
    }

    private void suspendCoach() {
        Long user = jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        var reply = patch("/api/admin/users/" + user + "/suspend", fixtures.adminToken(), "{\"reason\":\"it\"}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
    }

    /** Tokens at the default 100 EGP a price costs, rounded up. */
    private static int tokensFor(BigDecimal egp) {
        return egp.divide(new BigDecimal("100"), 0, java.math.RoundingMode.CEILING).intValueExact();
    }

    private Long register(Long client, String method) {
        return register(client, method, null);
    }

    private Long register(Long client, String method, String promo) {
        inTransaction(() -> classRegistrationService.register(classId, client, promo, method, null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? "
                + "AND client_profile_id = ? AND status = 'REGISTERED'", Long.class, classId, client);
    }

    private Long waitlisted() {
        Long client = fixtures.client();
        var joined = post("/api/waitlist/classes/" + classId, fixtures.tokenForClient(client), null, "{}");
        assertThat(joined.status()).as(joined.body()).isEqualTo(201);
        return client;
    }

    private Long paymentOf(Long registration) {
        return jdbc.queryForObject("SELECT id FROM payments WHERE class_registration_id = ?", Long.class, registration);
    }

    private String paymentState(Long payment) {
        return jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments WHERE id = ?",
                String.class, payment);
    }

    private boolean active() {
        return jdbc.queryForObject("SELECT is_active FROM class_schedules WHERE id = ?", Boolean.class, classId);
    }

    private String registrationStatus(Long registration) {
        return jdbc.queryForObject("SELECT status FROM class_registrations WHERE id = ?", String.class, registration);
    }

    private long notifications(Long userId, String key) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND message_key = ?",
                Long.class, userId, key);
    }

    private Long userOfClient(Long client) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
    }

    private Long manager() {
        return jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
    }

    /** The gym scanning the place's code, as far as Send is concerned. */
    private void gymScanned(Long registration) {
        int scanned = jdbc.update("UPDATE qr_credentials SET status = 'USED', used_by_user_id = ?, used_at = now(), "
                + "use_count = 1 WHERE class_registration_id = ?", manager(), registration);
        assertThat(scanned).as("the place has a code").isEqualTo(1);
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

    private static final String QUEUE = "/api/admin/classes/no-coach-cancellations";

    private HttpReply refundOne(Long registration) {
        return post(QUEUE + "/registrations/" + registration + "/refund", fixtures.adminToken(), null, "{}");
    }

    private HttpReply refundAll() {
        return post(QUEUE + "/" + classId + "/refund-all", fixtures.adminToken(), null, "{}");
    }

    private HttpReply send(Long payment) {
        return post("/api/admin/payouts/payments/" + payment + "/send", fixtures.adminToken(), null, "{}");
    }

    private JsonNode queueRowFor(Long registration) throws Exception {
        var reply = get(QUEUE, fixtures.adminToken());
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        for (JsonNode cls : new ObjectMapper().readTree(reply.body())) {
            for (JsonNode p : cls.get("participants")) {
                if (p.get("registrationId").asLong() == registration) return p;
            }
        }
        return null;
    }

    private static String id(Long id) {
        return "\"id\":" + id + ",";
    }

    // ── listed, marked ────────────────────────────────────────────────────

    @Test
    @DisplayName("waiting for a coach: listed in the client feed and the gym's timetable, marked, waitlist only")
    void listedWithMarker() {
        suspendCoach();
        String clientToken = fixtures.tokenForClient(fixtures.client());

        var feed = get("/api/classes?limit=50", clientToken);
        assertThat(feed.status()).isEqualTo(200);
        assertThat(feed.body()).contains(id(classId));
        var timetable = get("/api/gyms/" + gym + "/classes", clientToken);
        assertThat(timetable.body()).contains(id(classId)).contains("\"needsNewCoach\":true");

        assertThatThrownBy(() -> register(fixtures.client(), "VISA"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("new coach");
        waitlisted();
    }

    // ── the job ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("still coachless at start − 2h: cancelled then, not a minute before; places cancelled, waitlist closed, everyone told")
    void cancelledAtTwoHoursBefore() {
        Long card = fixtures.client();
        Long tokenClient = fixtures.client();
        fixtures.tokens(tokenClient, tokensFor(PRICE));
        Long cardReg = register(card, "VISA");
        Long tokenReg = register(tokenClient, "TOKENS");
        suspendCoach();
        Long waiting = waitlisted();
        BigDecimal escrow = fixtures.platformBalance();

        job.cancelDue(at(7, 59));
        assertThat(active()).as("2h01 before: not yet").isTrue();
        assertThat(registrationStatus(cardReg)).isEqualTo("REGISTERED");

        job.cancelDue(at(8, 0));
        assertThat(active()).isFalse();
        assertThat(jdbc.queryForObject("SELECT cancelled_no_coach_at IS NOT NULL FROM class_schedules WHERE id = ?",
                Boolean.class, classId)).isTrue();
        assertThat(registrationStatus(cardReg)).isEqualTo("CANCELLED");
        assertThat(registrationStatus(tokenReg)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE class_schedule_id = ? "
                + "AND client_profile_id = ?", String.class, classId, waiting)).isEqualTo("EXPIRED");

        // No money moves: the card place stays held, nobody is credited.
        assertThat(paymentState(paymentOf(cardReg))).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.clientBalance(card)).isEqualByComparingTo("0");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrow);
        // The Token place likewise: its payment stays held, no Tokens come back
        // until admin refunds it, and nobody is charged.
        assertThat(paymentState(paymentOf(tokenReg))).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.tokenBalance(tokenClient)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM penalty_charges WHERE class_registration_id = ?",
                Long.class, tokenReg)).isZero();

        assertThat(notifications(userOfClient(card), "class.cancelledNoCoach")).isEqualTo(1);
        assertThat(notifications(userOfClient(tokenClient), "class.cancelledNoCoach")).isEqualTo(1);
        assertThat(notifications(userOfClient(waiting), "class.cancelledNoCoachWaitlist")).isEqualTo(1);
        assertThat(notifications(manager(), "class.cancelledNoCoachGym")).isEqualTo(1);

        // A second run finds nothing to do and tells nobody twice.
        job.cancelDue(at(8, 5));
        assertThat(notifications(userOfClient(card), "class.cancelledNoCoach")).isEqualTo(1);
        assertThat(notifications(manager(), "class.cancelledNoCoachGym")).isEqualTo(1);
    }

    @Test
    @DisplayName("reassigned in time: the job leaves it alone")
    void reassignedInTimeIsKept() {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        suspendCoach();
        Long replacement = fixtures.coach();
        fixtures.affiliate(replacement, gym);
        var assigned = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + replacement + "}");
        assertThat(assigned.status()).as(assigned.body()).isEqualTo(200);

        job.cancelDue(at(8, 30));
        assertThat(active()).isTrue();
        assertThat(registrationStatus(reg)).isEqualTo("REGISTERED");
    }

    @Test
    @DisplayName("flagged with under 2h to go: cancelled on the next run, even once started; not after it ended")
    void lateFlagCancelledOnNextRun() {
        suspendCoach();
        job.cancelDue(at(10, 30));
        assertThat(active()).as("started but not ended").isFalse();

        Long other = fixtures.classSchedule(gym, 5);
        jdbc.update("UPDATE class_schedules SET needs_new_coach = true WHERE id = ?", other);
        job.cancelDue(at(11, 0));
        assertThat(jdbc.queryForObject("SELECT is_active FROM class_schedules WHERE id = ?", Boolean.class, other))
                .as("ended: history, not the job's").isTrue();
    }

    @Test
    @DisplayName("a class scheduled with no coach is cancelled at start − 2h too (owner, 2026-09-24)")
    void unstaffedClassCancelledToo() {
        // Used to be left alone: only a suspended coach's class was flagged.
        // Any class without a coach two hours out is cancelled now —
        // ClassWithoutCoachCancelledIT covers it in full.
        Long unstaffed = fixtures.classSchedule(gym, 5);
        job.cancelDue(at(9, 0));
        assertThat(jdbc.queryForObject("SELECT is_active FROM class_schedules WHERE id = ?", Boolean.class, unstaffed))
                .isFalse();
    }

    @Test
    @DisplayName("once cancelled: no coach can be assigned, and nobody registers or waitlists")
    void cannotBeReopened() {
        suspendCoach();
        job.cancelDue(at(8, 0));

        Long replacement = fixtures.coach();
        fixtures.affiliate(replacement, gym);
        var assigned = patch("/api/gyms/" + gym + "/classes/" + classId + "/assign-coach",
                fixtures.tokenForGymManager(gym), "{\"coachProfileId\":" + replacement + "}");
        assertThat(assigned.status()).as(assigned.body()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT coach_profile_id FROM class_schedules WHERE id = ?",
                Long.class, classId)).isNull();
        assertThat(active()).isFalse();

        Long client = fixtures.client();
        assertThat(post("/api/waitlist/classes/" + classId, fixtures.tokenForClient(client), null, "{}").status())
                .isEqualTo(409);
    }

    @Test
    @DisplayName("promo use on a cancelled place is given back")
    void promoUseGivenBack() {
        String code = fixtures.promoCode(new BigDecimal("10.00"), false, 1);
        Long client = fixtures.client();
        Long reg = register(client, "VISA", code);
        suspendCoach();
        job.cancelDue(at(8, 0));
        assertThat(jdbc.queryForObject("SELECT use_returned FROM promo_code_redemptions WHERE context_type = 'CLASS' "
                + "AND context_id = ?", Boolean.class, reg)).isTrue();
    }

    // ── money: held, not sendable, refunded by admin ─────────────────────

    @Test
    @DisplayName("held money of a cancelled class cannot be sent, even after the gym scanned; it waits in the no-coach queue")
    void notSendable() throws Exception {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        Long payment = paymentOf(reg);
        gymScanned(reg);
        suspendCoach();
        BigDecimal gymBefore = jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym);

        assertThat(send(payment).status()).as("not while it has no coach").isEqualTo(409);
        job.cancelDue(at(8, 0));
        assertThat(send(payment).status()).as("not once cancelled").isEqualTo(409);
        assertThat(get("/api/admin/payouts", fixtures.adminToken()).body()).doesNotContain(id(payment));
        assertThat(paymentState(payment)).isEqualTo("COMPLETED/HELD");
        assertThat(jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym))
                .isEqualByComparingTo(gymBefore);

        JsonNode row = queueRowFor(reg);
        assertThat(row).isNotNull();
        assertThat(row.get("status").asText()).isEqualTo("HELD");
        assertThat(row.get("refundable").decimalValue()).isEqualByComparingTo(PRICE);
    }

    @Test
    @DisplayName("admin refunds one place: full price to My Credit out of escrow, once; a second press is refused")
    void refundOneOnce() throws Exception {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        Long payment = paymentOf(reg);
        suspendCoach();
        job.cancelDue(at(8, 0));
        BigDecimal escrow = fixtures.platformBalance();

        var first = refundOne(reg);
        assertThat(first.status()).as(first.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(PRICE);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrow.subtract(PRICE));
        assertThat(paymentState(payment)).startsWith("REFUNDED");
        assertThat(notifications(userOfClient(client), "class.noCoachRefunded")).isEqualTo(1);
        assertThat(queueRowFor(reg).get("status").asText()).isEqualTo("REFUNDED");

        assertThat(refundOne(reg).status()).isEqualTo(409);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(PRICE);
        assertThat(send(payment).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("money sent before the cancellation is refundable too: it comes back off the gym (owner decision 2026-09-20)")
    void moneyAlreadySentIsClawedBack() throws Exception {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        Long payment = paymentOf(reg);
        // Scanned and sent while the class still had its coach.
        gymScanned(reg);
        assertThat(send(payment).status()).as("sent before anything went wrong").isEqualTo(200);
        BigDecimal gymAfterSend = jdbc.queryForObject(
                "SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym);
        BigDecimal coachAfterSend = jdbc.queryForObject(
                "SELECT credit_balance FROM coach_profiles WHERE id = ?", BigDecimal.class, coach);
        assertThat(gymAfterSend.add(coachAfterSend)).as("both sides were paid, between them the price")
                .isEqualByComparingTo(PRICE);

        suspendCoach();
        job.cancelDue(at(8, 0));

        JsonNode row = queueRowFor(reg);
        assertThat(row).isNotNull();
        assertThat(row.get("status").asText()).as("admin can see where the money went").isEqualTo("PAID_OUT");
        assertThat(row.get("refundable").decimalValue()).isEqualByComparingTo(PRICE);

        var refund = refundOne(reg);
        assertThat(refund.status()).as(refund.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).as("the client is made whole").isEqualByComparingTo(PRICE);
        BigDecimal gymAfterRefund = jdbc.queryForObject(
                "SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym);
        BigDecimal coachAfterRefund = jdbc.queryForObject(
                "SELECT credit_balance FROM coach_profiles WHERE id = ?", BigDecimal.class, coach);
        assertThat(gymAfterRefund.add(coachAfterRefund))
                .as("taken back off the two who were paid, each its own share")
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(gymAfterRefund).isEqualByComparingTo(gymAfterSend.subtract(gymAfterSend));
        assertThat(coachAfterRefund).isEqualByComparingTo(coachAfterSend.subtract(coachAfterSend));
        assertThat(queueRowFor(reg).get("status").asText()).isEqualTo("REFUNDED");
        assertThat(refundOne(reg).status()).as("once").isEqualTo(409);
    }

    @Test
    @DisplayName("sent, then the coach is reinstated: the refund still comes off the coach, and no money is invented")
    void clawBackSurvivesReinstatement() throws Exception {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        Long payment = paymentOf(reg);
        gymScanned(reg);
        assertThat(send(payment).status()).isEqualTo(200);
        suspendCoach();
        job.cancelDue(at(8, 0));

        // The coach serves their suspension and comes back; the class stays
        // cancelled, but their share of it is still in their balance.
        Long coachUser = jdbc.queryForObject(
                "SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
        assertThat(patch("/api/admin/users/" + coachUser + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}").status()).isEqualTo(200);

        BigDecimal before = ledger();
        var refund = refundOne(reg);
        assertThat(refund.status()).as(refund.body()).isEqualTo(200);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(PRICE);
        assertThat(ledger()).as("every piastre the client got came off somebody")
                .isEqualByComparingTo(before);
    }

    /** Client + coach + gym + escrow. A refund moves money between them; it never makes any. */
    private BigDecimal ledger() {
        BigDecimal parties = jdbc.queryForObject("""
                SELECT (SELECT COALESCE(SUM(credit_balance), 0) FROM client_profiles)
                     + (SELECT COALESCE(SUM(credit_balance), 0) FROM coach_profiles)
                     + (SELECT COALESCE(SUM(credit_balance), 0) FROM gyms)
                """, BigDecimal.class);
        return parties.add(fixtures.platformBalance());
    }

    @Test
    @DisplayName("a place of a class not cancelled for no coach is not this queue's to refund")
    void onlyNoCoachCancellations() {
        Long reg = register(fixtures.client(), "VISA");
        assertThat(refundOne(reg).status()).isIn(404, 409);
        assertThat(paymentState(paymentOf(reg))).isEqualTo("COMPLETED/HELD");
    }

    @Test
    @DisplayName("refund all: every held place once — card to My Credit, Tokens back as Tokens; pressing it again refunds nothing")
    void refundAllOnce() {
        Long a = fixtures.client();
        Long b = fixtures.client();
        Long c = fixtures.client();
        register(a, "VISA");
        register(b, "VISA");
        fixtures.tokens(c, tokensFor(PRICE));
        register(c, "TOKENS");
        suspendCoach();
        job.cancelDue(at(8, 0));
        BigDecimal escrow = fixtures.platformBalance();

        var first = refundAll();
        assertThat(first.status()).as(first.body()).isEqualTo(200);
        assertThat(first.body()).contains("\"refunded\":3");
        assertThat(fixtures.clientBalance(a)).isEqualByComparingTo(PRICE);
        assertThat(fixtures.clientBalance(b)).isEqualByComparingTo(PRICE);
        assertThat(fixtures.clientBalance(c)).as("a Token place is never refunded into EGP").isEqualByComparingTo("0");
        assertThat(fixtures.tokenBalance(c)).isEqualTo(tokensFor(PRICE));
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrow.subtract(PRICE.multiply(new BigDecimal("3"))));

        var again = refundAll();
        assertThat(again.status()).isEqualTo(200);
        assertThat(again.body()).contains("\"refunded\":0");
        assertThat(fixtures.clientBalance(a)).isEqualByComparingTo(PRICE);
        assertThat(fixtures.tokenBalance(c)).as("not twice").isEqualTo(tokensFor(PRICE));
    }

    /** Fails (all eight answer 200) with refundOne reading the payment
     *  unlocked (findByClassRegistrationId) — tried. */
    @Test
    @DisplayName("race: eight refunds of one place at once pay it back exactly once")
    void concurrentRefundsPayOnce() {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        suspendCoach();
        job.cancelDue(at(8, 0));
        BigDecimal escrow = fixtures.platformBalance();

        var attempts = race(8, () -> {
            var r = refundOne(reg);
            if (r.status() != 200) throw new IllegalStateException(String.valueOf(r.status()));
            return r;
        });
        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(PRICE);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrow.subtract(PRICE));
    }

    /** Fails (a Send answers 200) with the classWithoutItsCoach refusal in
     *  QrPayoutService.sendPayment removed — tried. */
    @Test
    @DisplayName("race: refund-all and a Send together — the refund lands once, the Send never pays")
    void refundRacingSend() {
        Long client = fixtures.client();
        Long reg = register(client, "VISA");
        Long payment = paymentOf(reg);
        gymScanned(reg);
        suspendCoach();
        job.cancelDue(at(8, 0));
        BigDecimal gymBefore = jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym);

        var turn = new java.util.concurrent.atomic.AtomicInteger();
        var attempts = race(6, () -> {
            boolean refund = turn.getAndIncrement() % 2 == 0;
            var r = refund ? refundAll() : send(payment);
            return (refund ? "refund:" : "send:") + r.status();
        });
        assertThat(attempts).allMatch(a -> a.succeeded() && !"send:200".equals(a.value()));
        assertThat(fixtures.clientBalance(client)).isEqualByComparingTo(PRICE);
        assertThat(jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gym))
                .isEqualByComparingTo(gymBefore);
        assertThat(paymentState(payment)).startsWith("REFUNDED");
    }

    @Test
    @DisplayName("the queue is admin's alone")
    void adminOnly() {
        suspendCoach();
        job.cancelDue(at(8, 0));
        assertThat(get(QUEUE, fixtures.tokenForGymManager(gym)).status()).isEqualTo(403);
        assertThat(get(QUEUE, fixtures.tokenForClient(fixtures.client())).status()).isEqualTo(403);
    }
}
