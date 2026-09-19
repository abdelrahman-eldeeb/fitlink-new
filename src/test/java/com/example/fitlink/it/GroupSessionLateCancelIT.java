package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.qr.service.QrPayoutService;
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
 * Owner rule, 2026-09-18 (round 2, decision A): a group session follows the
 * class rule. A client who cancels a paid place on a group slot (capacity above
 * one) inside two hours gets half back, and the kept half waits in admin credit
 * for the coach. If the coach then calls the whole session off — cancels every
 * booking still on it, or is suspended with somebody still booked — the coach
 * loses the kept half and it goes back to the client. If nobody else was still
 * booked, it stays sendable.
 *
 * <p>Owner rule, 2026-09-19: cancelling <em>one</em> of several clients is not
 * calling the session off, and forfeits nothing. Cancelling them one by one
 * until none is left is: the coach's cancel that leaves nobody CONFIRMED or
 * COMPLETED on the slot is the one that forfeits (LateCancellationFees). A
 * client who leaves on their own does not make the coach's earlier cancels
 * count.
 *
 * <p>A one-to-one slot is unchanged: the late cancel already cancelled that
 * session, so whatever the coach does afterwards with the freed slot does not
 * touch the fee.
 *
 * <p>The mirror of {@link GymCancelAfterLateCancelIT}, and built on the same
 * LateCancellationFees and the same locked refund.
 */
class GroupSessionLateCancelIT extends IntegrationTestBase {

    private static final BigDecimal SESSION = new BigDecimal("500.00");
    private static final BigDecimal HALF = new BigDecimal("250.00");

    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private QrPayoutService qrPayoutService;
    @Autowired private LateCancellationFees lateCancellationFees;
    @Autowired private AvailabilitySlotRepository availabilitySlotRepository;

    // ── fixtures ─────────────────────────────────────────────────────────

    private Long book(Long clientId, Long slotId) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                clientId, slotId, "IN_PERSON", null, null, null, null, false, false, "VISA"))).id();
    }

    private Long bookOnline(Long clientId, Long slotId) {
        return inTransaction(() -> bookingService.createBooking(new CreateBookingRequest(
                clientId, slotId, "ONLINE", null, null, null, null, false, false, "VISA"))).id();
    }

    /** Every booking on the slot now starts in an hour, so a cancel is late. */
    private void startsInAnHour(Long slotId) {
        jdbc.update("UPDATE bookings SET scheduled_start = now() + interval '1 hour', "
                + "scheduled_end = now() + interval '2 hour' WHERE availability_slot_id = ?", slotId);
    }

    private int clientCancels(Long bookingId, Long clientId) {
        return patch("/api/bookings/" + bookingId + "/cancel", fixtures.tokenForClient(clientId), null).status();
    }

    private int coachCancels(Long bookingId, Long coachId) {
        return patch("/api/bookings/" + bookingId + "/coach-cancel", fixtures.tokenForCoach(coachId), null).status();
    }

    private Long userOfCoach(Long coachId) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coachId);
    }

    private int suspendCoach(Long coachId) {
        return patch("/api/admin/users/" + userOfCoach(coachId) + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"IT\",\"durationDays\":null}").status();
    }

    private int reinstateCoach(Long coachId) {
        return patch("/api/admin/users/" + userOfCoach(coachId) + "/status", fixtures.adminToken(),
                "{\"status\":\"ACTIVE\"}").status();
    }

    private Long paymentId(Long bookingId) {
        return jdbc.queryForObject("SELECT id FROM payments WHERE booking_id = ?", Long.class, bookingId);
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

    private boolean inCoachWaiting(Long coachId, Long paymentId) {
        return qrPayoutService.waitingForCoach(coachId).stream()
                .anyMatch(r -> "PAYMENT".equals(r.source()) && paymentId.equals(r.id()));
    }

    private void coachSuspension(Long slotId) {
        inTransaction(() -> lateCancellationFees.onCoachSuspension(
                availabilitySlotRepository.findById(slotId).orElseThrow()));
    }

    // ── somebody else still booked: the client gets the half back ────────

    @Test
    @DisplayName("Coach cancels a group session another client is still on: the late canceller's kept half comes back")
    void coachCancellingTheOthersRefundsTheHalf() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 3);
        Long late = fixtures.client();
        Long other = fixtures.client();
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long lateBooking = book(late, slot);
        Long otherBooking = book(other, slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(HALF);
        Long paymentId = paymentId(lateBooking);
        BigDecimal coachBefore = fixtures.coachBalance(coach);

        assertThat(coachCancels(otherBooking, coach)).isEqualTo(200);

        assertThat(fixtures.clientBalance(other)).as("the other booking, refunded as before").isEqualByComparingTo(SESSION);
        assertThat(fixtures.clientBalance(late)).as("both halves back").isEqualByComparingTo(SESSION);
        assertThat(paymentState(paymentId)).startsWith("REFUNDED");
        assertThat(fixtures.platformBalance()).as("escrow holds nothing for this session").isEqualByComparingTo(escrowBefore);
        assertThat(inAdminQueue(paymentId)).as("not in admin's Send money").isFalse();
        assertThat(inCoachWaiting(coach, paymentId)).as("not in the coach's Waiting to be paid out").isFalse();
        assertThat(send(paymentId).status()).as("a send after the refund is refused").isEqualTo(409);
        // The coach's own flat cancellation fee is the only thing that moved on their side.
        assertThat(fixtures.coachBalance(coach)).isLessThanOrEqualTo(coachBefore);
    }

    @Test
    @DisplayName("Coach suspended with a group session another client is still on: the kept half comes back")
    void suspensionWithOthersStillOnRefundsTheHalf() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 3);
        Long late = fixtures.client();
        Long other = fixtures.client();
        BigDecimal escrowBefore = fixtures.platformBalance();
        Long lateBooking = book(late, slot);
        book(other, slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);

        assertThat(suspendCoach(coach)).isEqualTo(200);

        assertThat(fixtures.clientBalance(other)).isEqualByComparingTo(SESSION);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(SESSION);
        assertThat(paymentState(paymentId)).startsWith("REFUNDED");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore);
        assertThat(inAdminQueue(paymentId)).isFalse();
        assertThat(send(paymentId).status()).isEqualTo(409);
    }

    // ── one of several is not the session: nothing forfeited ─────────────

    @Test
    @DisplayName("Coach cancels one of two clients still on the group session: the kept half stays the coach's")
    void cancellingOneOfSeveralForfeitsNothing() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 4);
        Long late = fixtures.client();
        Long lateBooking = book(late, slot);
        Long second = book(fixtures.client(), slot);
        book(fixtures.client(), slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);
        BigDecimal escrowBefore = fixtures.platformBalance();

        assertThat(coachCancels(second, coach)).isEqualTo(200);

        assertThat(fixtures.clientBalance(late)).as("still only the half").isEqualByComparingTo(HALF);
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED/HELD");
        assertThat(inCoachWaiting(coach, paymentId)).isTrue();
        assertThat(fixtures.platformBalance()).as("only the cancelled client's own payment left escrow")
                .isEqualByComparingTo(escrowBefore.subtract(SESSION));
        assertThat(send(paymentId).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Coach cancels everyone left, one by one: the last cancel calls the session off and returns the half")
    void cancellingEveryoneOneByOneForfeitsOnTheLast() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 4);
        Long late = fixtures.client();
        Long lateBooking = book(late, slot);
        Long second = book(fixtures.client(), slot);
        Long third = book(fixtures.client(), slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);

        assertThat(coachCancels(second, coach)).isEqualTo(200);
        assertThat(paymentState(paymentId)).as("somebody is still on it").isEqualTo("COMPLETED/HELD");

        assertThat(coachCancels(third, coach)).isEqualTo(200);
        assertThat(paymentState(paymentId)).as("nobody is left: called off").startsWith("REFUNDED");
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(SESSION);
        assertThat(inAdminQueue(paymentId)).isFalse();
        assertThat(send(paymentId).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("The last client leaves on their own after the coach cancelled another: not called off, the half stands")
    void lastClientLeavingThemselvesIsNotTheCoachCallingItOff() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 4);
        Long late = fixtures.client();
        Long leaver = fixtures.client();
        Long lateBooking = book(late, slot);
        Long second = book(fixtures.client(), slot);
        Long leaversBooking = book(leaver, slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);

        assertThat(coachCancels(second, coach)).isEqualTo(200);
        assertThat(clientCancels(leaversBooking, leaver)).isEqualTo(200);

        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED/HELD");
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(HALF);
        assertThat(send(paymentId).status()).isEqualTo(200);
    }

    /**
     * The coach's part of the kept half went out on its own while the gym was
     * suspended (owner decision 2026-09-19); then the coach calls the session
     * off. Only the gym's part is still held, so only that comes back — the
     * coach's part is logged as already sent, like a half sent in full.
     *
     * <p>An online session: a suspended gym takes its coaches' in-person
     * sessions with it at the moment of suspension (SuspensionCascadeService),
     * so only an online one is still there for the coach to call off.
     */
    @Test
    @DisplayName("Called off after the coach's part of the kept half was sent: only the held gym part comes back")
    void calledOffAfterOneShareSentReturnsOnlyTheHeldShare() {
        Long gym = fixtures.gym();
        Long coach = fixtures.coach();
        fixtures.affiliate(coach, gym);
        Long online = jdbc.queryForObject("INSERT INTO session_types (name, category, is_active) "
                + "VALUES ('Online Session', 'COACH', true) RETURNING id", Long.class);
        jdbc.update("INSERT INTO coach_session_pricing (coach_profile_id, session_type_id, price_egp) "
                + "VALUES (?, ?, 500.00)", coach, online);
        Long slot = fixtures.slot(coach, 3, com.example.fitlink.workinghours.model.DeliveryMode.ONLINE,
                java.time.LocalTime.of(10, 0));
        Long late = fixtures.client();
        Long lateBooking = bookOnline(late, slot);
        Long other = bookOnline(fixtures.client(), slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);
        Long manager = jdbc.queryForObject("SELECT manager_user_id FROM gyms WHERE id = ?", Long.class, gym);
        assertThat(patch("/api/admin/users/" + manager + "/suspend", fixtures.adminToken(),
                "{\"reason\":\"IT\",\"durationDays\":null}").status()).isEqualTo(200);
        BigDecimal coachBefore = fixtures.coachBalance(coach);
        assertThat(send(paymentId).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coach)).as("the coach's 70% of the half")
                .isEqualByComparingTo(coachBefore.add(new BigDecimal("175.00")));

        assertThat(coachCancels(other, coach)).isEqualTo(200);

        assertThat(fixtures.clientBalance(late)).as("half, plus the gym's held 75")
                .isEqualByComparingTo(new BigDecimal("325.00"));
        assertThat(paymentState(paymentId)).as("nothing held any more; the coach's part stays earned")
                .isEqualTo("COMPLETED/RELEASED");
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(inAdminQueue(paymentId)).isFalse();
    }

    /**
     * The coach cancels the last two bookings at the same moment. Each cancel
     * alone sees the other still on; the slot's row lock makes them take turns,
     * so the second one sees nobody left and calls the session off. Without it
     * both would see the other and neither would forfeit.
     */
    @Test
    @DisplayName("Coach cancels the last two bookings at once: exactly one of them calls the session off")
    void twoLastCancelsAtOnceStillCallItOff() {
        for (int round = 0; round < 5; round++) {
            Long coach = fixtures.coach();
            Long slot = fixtures.slot(coach, 4);
            Long late = fixtures.client();
            Long lateBooking = book(late, slot);
            Long second = book(fixtures.client(), slot);
            Long third = book(fixtures.client(), slot);
            startsInAnHour(slot);
            clientCancels(lateBooking, late);
            Long paymentId = paymentId(lateBooking);

            AtomicInteger turn = new AtomicInteger();
            List<Attempt<Object>> attempts = race(2, () -> {
                Long booking = turn.getAndIncrement() == 0 ? second : third;
                return inTransaction(() -> bookingService.coachCancelBooking(booking, coach));
            });

            assertThat(attempts).as("round %d: %s", round, attempts).allMatch(Attempt::succeeded);
            assertThat(paymentState(paymentId)).as("round %d", round).startsWith("REFUNDED");
            assertThat(fixtures.clientBalance(late)).as("round %d: the half came back once", round)
                    .isEqualByComparingTo(SESSION);
        }
    }

    // ── nobody else still booked: the coach keeps it ─────────────────────

    @Test
    @DisplayName("Coach suspended with nobody else still on the group session: the half stays held, sendable once reinstated")
    void nobodyElseKeepsTheHalfForTheCoach() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 3);
        Long late = fixtures.client();
        Long early = fixtures.client();
        Long lateBooking = book(late, slot);
        Long earlyBooking = book(early, slot);
        // Somebody else was on it once, but cancelled in good time: they do not count.
        assertThat(clientCancels(earlyBooking, early)).isEqualTo(200);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);
        BigDecimal escrowBefore = fixtures.platformBalance();
        BigDecimal coachBefore = fixtures.coachBalance(coach);

        assertThat(suspendCoach(coach)).isEqualTo(200);
        coachSuspension(slot);

        assertThat(fixtures.clientBalance(late)).as("still only the half").isEqualByComparingTo(HALF);
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED/HELD");
        assertThat(inAdminQueue(paymentId)).isTrue();
        // Decision B: held, not lost, while the coach is suspended.
        assertThat(send(paymentId).status()).as("no payout to a suspended coach").isEqualTo(409);
        assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(coachBefore);

        assertThat(reinstateCoach(coach)).isEqualTo(200);
        assertThat(send(paymentId).status()).isEqualTo(200);
        assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(coachBefore.add(HALF));
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(escrowBefore.subtract(HALF));
    }

    @Test
    @DisplayName("One-to-one session: the coach cancelling whoever took the freed slot leaves the late fee alone")
    void oneToOneIsUnchanged() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 1);
        Long late = fixtures.client();
        Long lateBooking = book(late, slot);
        startsInAnHour(slot);
        assertThat(clientCancels(lateBooking, late)).isEqualTo(200);
        Long paymentId = paymentId(lateBooking);
        Long next = fixtures.client();
        Long nextBooking = book(next, slot);
        startsInAnHour(slot);

        assertThat(coachCancels(nextBooking, coach)).isEqualTo(200);

        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(HALF);
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED/HELD");
        assertThat(send(paymentId).status()).isEqualTo(200);
    }

    // ── retries and races ────────────────────────────────────────────────

    @Test
    @DisplayName("Refunding a group session's kept half twice pays it back once")
    void refundIsIdempotent() {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 3);
        Long late = fixtures.client();
        Long lateBooking = book(late, slot);
        book(fixtures.client(), slot);
        startsInAnHour(slot);
        clientCancels(lateBooking, late);

        coachSuspension(slot);
        BigDecimal again = inTransaction(() -> paymentService.refundHeldLateCancellationFeeForBooking(lateBooking));
        coachSuspension(slot);

        assertThat(again).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(SESSION);
    }

    /**
     * Admin's Send and the coach's cancellation, released together, ten times.
     * Same shape as the class version; the payment's row lock is what makes it
     * one or the other.
     */
    @Test
    @DisplayName("Admin sends while the coach cancels: the kept half goes to exactly one of coach or client")
    void sendRacingCoachCancelPaysOnce() {
        for (int round = 0; round < 10; round++) {
            Long coach = fixtures.coach();
            Long slot = fixtures.slot(coach, 3);
            Long late = fixtures.client();
            Long lateBooking = book(late, slot);
            book(fixtures.client(), slot);
            startsInAnHour(slot);
            clientCancels(lateBooking, late);
            Long paymentId = paymentId(lateBooking);
            BigDecimal coachBefore = fixtures.coachBalance(coach);
            BigDecimal escrowBefore = fixtures.platformBalance();

            AtomicInteger turn = new AtomicInteger();
            List<Attempt<Object>> attempts = race(2, () -> turn.getAndIncrement() == 0
                    ? inTransaction(() -> qrPayoutService.sendPayment(paymentId, null))
                    : inTransaction(() -> {
                        lateCancellationFees.onCoachSuspension(availabilitySlotRepository.findById(slot).orElseThrow());
                        return null;
                    }));

            assertThat(attempts.stream().filter(a -> !a.succeeded())
                    .allMatch(a -> a.error() instanceof ConflictException))
                    .as("the only acceptable failure is Send losing the claim: %s", attempts).isTrue();
            BigDecimal toCoach = fixtures.coachBalance(coach).subtract(coachBefore);
            BigDecimal toClient = fixtures.clientBalance(late).subtract(HALF);
            assertThat(toCoach.add(toClient)).as("round %d: the kept half went somewhere, once", round)
                    .isEqualByComparingTo(HALF);
            assertThat(toCoach.signum() == 0 || toClient.signum() == 0).as("round %d: not to both", round).isTrue();
            assertThat(fixtures.platformBalance()).as("round %d: escrow gave it up once", round)
                    .isEqualByComparingTo(escrowBefore.subtract(HALF));
        }
    }

    @Test
    @DisplayName("Send pressed while the coach's cancellation is mid-refund waits for it, then is refused")
    void sendDuringUncommittedRefundIsRefused() throws Exception {
        Long coach = fixtures.coach();
        Long slot = fixtures.slot(coach, 3);
        Long late = fixtures.client();
        Long lateBooking = book(late, slot);
        book(fixtures.client(), slot);
        startsInAnHour(slot);
        clientCancels(lateBooking, late);
        Long paymentId = paymentId(lateBooking);
        BigDecimal coachBefore = fixtures.coachBalance(coach);

        var refunded = new java.util.concurrent.CountDownLatch(1);
        var commit = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var cancel = pool.submit(() -> inTransaction(() -> {
                lateCancellationFees.onCoachSuspension(availabilitySlotRepository.findById(slot).orElseThrow());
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

        assertThat(fixtures.coachBalance(coach)).isEqualByComparingTo(coachBefore);
        assertThat(fixtures.clientBalance(late)).isEqualByComparingTo(SESSION);
        assertThat(paymentState(paymentId)).isEqualTo("REFUNDED/HELD");
    }
}
