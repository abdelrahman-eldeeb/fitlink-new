package com.example.fitlink.it;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.qr.service.QrPayoutService;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.schedule.service.LateCancellationFees;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Owner rule, 2026-09-18 (readiness report, round-1 answer 4): a client cancels
 * a paid class place inside two hours, half comes back and the kept half waits
 * in admin credit for the gym. If the gym then cancels the class, the kept half
 * still goes to the gym <b>only if nobody else was still on the class</b>.
 * Otherwise it goes back to the client, and admin can no longer send it.
 *
 * <p>"Somebody else still on the class" means another registration that was
 * REGISTERED or ATTENDED at the moment the gym cancelled. A place its holder
 * had already cancelled, early or late, does not count.
 *
 * <p>In production the realistic path is the gym's suspension cascade: a gym's
 * own deactivation is refused inside six hours of the start, and a late cancel
 * only exists inside two. The deactivate test moves the class out of that
 * window after the late cancel to exercise the same rule on the other path.
 */
class GymCancelAfterLateCancelIT extends IntegrationTestBase {

    private static final BigDecimal HALF = new BigDecimal("50.00");
    private static final BigDecimal CLASS = new BigDecimal("100.00");

    @Autowired private ClassRegistrationService classRegistrationService;
    @Autowired private PaymentService paymentService;
    @Autowired private QrPayoutService qrPayoutService;
    @Autowired private LateCancellationFees lateCancellationFees;
    @Autowired private ClassScheduleRepository classScheduleRepository;

    // ── fixtures ─────────────────────────────────────────────────────────

    private Long cardPlace(Long clientId, Long classId) {
        inTransaction(() -> classRegistrationService.register(classId, clientId, null, "VISA", null));
        return jdbc.queryForObject("SELECT id FROM class_registrations WHERE class_schedule_id = ? AND client_profile_id = ?",
                Long.class, classId, clientId);
    }

    private void startsInAnHour(Long classId) {
        jdbc.update("UPDATE class_schedules SET class_date = (now() + interval '1 hour')::date, "
                + "start_time = (now() + interval '1 hour')::time, "
                // Ends by midnight: run after 22:00, an hour-long class would end
                // "before" it starts and break chk_class_schedules_time.
                + "end_time = CASE WHEN (now() + interval '2 hour')::date > (now() + interval '1 hour')::date "
                + "THEN time '23:59:59' ELSE (now() + interval '2 hour')::time END WHERE id = ?", classId);
    }

    private void startsTomorrow(Long classId) {
        // A day after its current date, not after today: past 23:00 startsInAnHour
        // already put the class on tomorrow's date, and "tomorrow" would not move it.
        jdbc.update("UPDATE class_schedules SET class_date = class_date + 1 WHERE id = ?", classId);
    }

    private void clientCancels(Long classId, Long clientId) {
        inTransaction(() -> classRegistrationService.cancel(classId, clientId));
    }

    private int suspendGym(Long gymId) {
        Long managerId = jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gymId);
        return patch("/api/admin/users/" + managerId + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"IT\",\"durationDays\":null}").status();
    }

    private BigDecimal gymBalance(Long gymId) {
        return jdbc.queryForObject("SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gymId);
    }

    private Long paymentId(Long registrationId) {
        return jdbc.queryForObject("SELECT id FROM payments WHERE class_registration_id = ?", Long.class, registrationId);
    }

    private String paymentState(Long paymentId) {
        return jdbc.queryForObject("SELECT status || '/' || settlement_status FROM payments WHERE id = ?",
                String.class, paymentId);
    }

    private HttpReply send(Long paymentId) {
        return post("/api/admin/payouts/payments/" + paymentId + "/send", fixtures.adminToken(), null, "{}");
    }

    private boolean inAdminQueue(Long paymentId) {
        return qrPayoutService.queue().stream()
                .anyMatch(r -> "PAYMENT".equals(r.source()) && paymentId.equals(r.id()));
    }

    private boolean inGymWaiting(Long gymId, Long paymentId) {
        return qrPayoutService.waitingForGym(gymId).stream()
                .anyMatch(r -> "PAYMENT".equals(r.source()) && paymentId.equals(r.id()));
    }

    // ── nobody else on the class: the gym keeps it ───────────────────────

    @Test
    @DisplayName("Gym cancels a class nobody else was still on: the kept half stays sendable to the gym")
    void noOtherParticipantsKeepsTheHalfForTheGym() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long late = fixtures.client();
        Long early = fixtures.client();
        Long lateReg = cardPlace(late, classId);
        cardPlace(early, classId);
        // Somebody else was on it once, but cancelled in good time: they do not count.
        clientCancels(classId, early);
        startsInAnHour(classId);
        clientCancels(classId, late);
        BigDecimal escrowBefore = fixtures.platformBalance();
        BigDecimal gymBefore = gymBalance(gym);
        Long paymentId = paymentId(lateReg);

        assertThat(suspendGym(gym)).isEqualTo(200);

        assertThat(fixtures.clientBalance(late)).as("still only the half").isEqualByComparingTo(HALF);
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED/HELD");
        assertThat(inAdminQueue(paymentId)).isTrue();
        assertThat(inGymWaiting(gym, paymentId)).isTrue();

        // Not while the gym is suspended (owner rule 2026-09-18, round 2):
        // held, not lost, and sendable again once it is reinstated.
        assertThat(send(paymentId).status()).isEqualTo(409);
        assertThat(gymBalance(gym)).isEqualByComparingTo(gymBefore);
        Long managerId = jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
        assertThat(patch("/api/admin/users/" + managerId + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}").status()).isEqualTo(200);

        assertThat(send(paymentId).status()).isEqualTo(200);
        assertThat(gymBalance(gym)).isEqualByComparingTo(gymBefore.add(HALF));
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore.subtract(HALF));
    }

    // ── somebody else on the class: the client gets it back ──────────────

    @Test
    @DisplayName("Gym suspension cancels a class with another participant: the kept half goes back to the client")
    void otherParticipantRefundsTheHalfOnSuspension() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long late = fixtures.client();
        Long other = fixtures.client();
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long lateReg = cardPlace(late, classId);
        cardPlace(other, classId);
        startsInAnHour(classId);
        clientCancels(classId, late);
        BigDecimal gymBefore = gymBalance(gym);
        Long paymentId = paymentId(lateReg);

        assertThat(suspendGym(gym)).isEqualTo(200);

        assertThat(fixtures.clientBalance(other)).as("the other place, refunded as before").isEqualByComparingTo(CLASS);
        assertThat(fixtures.clientBalance(late)).as("both halves back").isEqualByComparingTo(CLASS);
        assertThat(paymentState(paymentId)).startsWith("REFUNDED");
        assertThat(fixtures.platformBalance()).as("escrow holds nothing for this class").isEqualByComparingTo(escrowBefore);
        assertThat(inAdminQueue(paymentId)).as("not in admin's Send money").isFalse();
        assertThat(inGymWaiting(gym, paymentId)).as("not in the gym's Waiting to be paid out").isFalse();

        assertThat(send(paymentId).status()).as("a send after the refund is refused").isEqualTo(409);
        assertThat(gymBalance(gym)).isEqualByComparingTo(gymBefore);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);
    }

    @Test
    @DisplayName("Gym deactivates a class with another participant: the kept half goes back to the client")
    void otherParticipantRefundsTheHalfOnDeactivation() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long late = fixtures.client();
        Long other = fixtures.client();
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long lateReg = cardPlace(late, classId);
        cardPlace(other, classId);
        startsInAnHour(classId);
        clientCancels(classId, late);
        // Out of the six-hour notice window, so the gym may deactivate.
        startsTomorrow(classId);
        Long paymentId = paymentId(lateReg);

        var reply = patch("/api/gyms/" + gym + "/classes/" + classId + "/deactivate",
                fixtures.tokenForGymManager(gym), null);
        assertThat(reply.status()).isEqualTo(200);

        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(CLASS);
        assertThat(fixtures.clientBalance(other)).isEqualByComparingTo(CLASS);
        assertThat(paymentState(paymentId)).startsWith("REFUNDED");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);
        var waiting = get("/api/gyms/" + gym + "/payouts/waiting", fixtures.tokenForGymManager(gym));
        assertThat(waiting.status()).isEqualTo(200);
        assertThat(waiting.body()).doesNotContain("\"id\":" + paymentId + ",");
        assertThat(send(paymentId).status()).isEqualTo(409);
    }

    // ── retries and races ────────────────────────────────────────────────

    @Test
    @DisplayName("Refunding the kept half twice pays it back once")
    void refundIsIdempotent() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long late = fixtures.client();
        Long lateReg = cardPlace(late, classId);
        cardPlace(fixtures.client(), classId);
        startsInAnHour(classId);
        clientCancels(classId, late);
        BigDecimal escrowBefore = fixtures.platformBalance();

        assertThat(suspendGym(gym)).isEqualTo(200);
        BigDecimal afterCancel = fixtures.clientBalance(late);
        BigDecimal again = inTransaction(() -> paymentService.refundHeldLateCancellationFee(lateReg));

        assertThat(again).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(afterCancel).isEqualByComparingTo(CLASS);
        // The other place's 100 and the kept 50 both left escrow, once each.
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore.subtract(CLASS).subtract(HALF));
    }

    /**
     * Admin's Send and the gym's cancellation, released together, ten times.
     * Driven at the service layer so the two land within the same instant; the
     * HTTP suspension does too much first to overlap reliably.
     *
     * <p>Verified able to fail: swap {@code findByClassRegistrationIdForUpdate}
     * for {@code findByClassRegistrationId} in
     * {@code PaymentServiceImpl.refundHeldLateCancellationFee}, and both sides
     * read HELD, so the gym is sent the half and the client is refunded it.
     */
    @Test
    @DisplayName("Admin sends while the gym cancels: the kept half goes to exactly one of gym or client")
    void sendRacingGymCancelPaysOnce() {
        for (int round = 0; round < 10; round++) {
            Long gym = fixtures.gym();
            Long classId = fixtures.classSchedule(gym, 5);
            Long late = fixtures.client();
            Long lateReg = cardPlace(late, classId);
            cardPlace(fixtures.client(), classId);
            startsInAnHour(classId);
            clientCancels(classId, late);
            Long paymentId = paymentId(lateReg);
            BigDecimal gymBefore = gymBalance(gym);
            BigDecimal escrowBefore = fixtures.platformBalance();

            AtomicInteger turn = new AtomicInteger();
            List<Attempt<Object>> attempts = race(2, () -> turn.getAndIncrement() == 0
                    ? inTransaction(() -> qrPayoutService.sendPayment(paymentId, null))
                    : inTransaction(() -> {
                        lateCancellationFees.onGymCancellation(classScheduleRepository.findById(classId).orElseThrow());
                        return null;
                    }));

            assertThat(attempts.stream().filter(a -> !a.succeeded())
                    .allMatch(a -> a.error() instanceof ConflictException))
                    .as("the only acceptable failure is Send losing the claim: %s", attempts).isTrue();
            BigDecimal toGym = gymBalance(gym).subtract(gymBefore);
            BigDecimal toClient = fixtures.clientBalance(late).subtract(HALF);
            assertThat(toGym.add(toClient)).as("round %d: the kept half went somewhere, once", round)
                    .isEqualByComparingTo(HALF);
            assertThat(toGym.signum() == 0 || toClient.signum() == 0).as("round %d: not to both", round).isTrue();
            assertThat(fixtures.platformBalance()).as("round %d: escrow gave it up once", round)
                    .isEqualByComparingTo(escrowBefore.subtract(HALF));
        }
    }

    /**
     * The interleaving the ten-round race can only hope to hit, forced: the gym's
     * cancellation has refunded the kept half but not committed, and admin
     * presses Send in that gap. Send must wait for it and then lose.
     *
     * <p>Send read the payment as COMPLETED/HELD before the refund committed, so
     * what stops it is the claim re-checking the row once the lock is free.
     * Verified able to fail: drop {@code status = COMPLETED} from
     * {@code PaymentRepository.claimForRelease}, and Send pays the gym a half
     * the client has already been given back.
     */
    @Test
    @DisplayName("Send pressed while the gym's cancellation is mid-refund waits for it, then is refused")
    void sendDuringUncommittedRefundIsRefused() throws Exception {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long late = fixtures.client();
        Long lateReg = cardPlace(late, classId);
        cardPlace(fixtures.client(), classId);
        startsInAnHour(classId);
        clientCancels(classId, late);
        Long paymentId = paymentId(lateReg);
        BigDecimal gymBefore = gymBalance(gym);

        var refunded = new java.util.concurrent.CountDownLatch(1);
        var commit = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var cancel = pool.submit(() -> inTransaction(() -> {
                lateCancellationFees.onGymCancellation(classScheduleRepository.findById(classId).orElseThrow());
                refunded.countDown();
                try {
                    commit.await(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(refunded.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var send = pool.submit(() -> inTransaction(() -> qrPayoutService.sendPayment(paymentId, null)));
            Thread.sleep(1000);
            commit.countDown();
            cancel.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertThatThrownBy(() -> send.get(20, java.util.concurrent.TimeUnit.SECONDS))
                    .hasCauseInstanceOf(ConflictException.class);
        } finally {
            commit.countDown();
            pool.shutdownNow();
        }

        assertThat(gymBalance(gym)).isEqualByComparingTo(gymBefore);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(CLASS);
        assertThat(paymentState(paymentId)).isEqualTo("REFUNDED/HELD");
    }

    @Test
    @DisplayName("Sent before the gym cancelled: no automatic claw-back, the gym keeps what it was paid")
    void alreadySentIsNotClawedBack() {
        Long gym = fixtures.gym();
        Long classId = fixtures.classSchedule(gym, 5);
        Long late = fixtures.client();
        Long lateReg = cardPlace(late, classId);
        cardPlace(fixtures.client(), classId);
        startsInAnHour(classId);
        clientCancels(classId, late);
        Long paymentId = paymentId(lateReg);
        assertThat(send(paymentId).status()).isEqualTo(200);
        BigDecimal gymAfterSend = gymBalance(gym);

        assertThat(suspendGym(gym)).isEqualTo(200);

        assertThat(gymBalance(gym)).isEqualByComparingTo(gymAfterSend);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(HALF);
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED/RELEASED");
    }

    private HttpReply get(String path, String token) {
        try {
            var b = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path)).GET();
            if (token != null) b.header("Authorization", "Bearer " + token);
            var r = java.net.http.HttpClient.newHttpClient().send(b.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(r.statusCode(), r.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
