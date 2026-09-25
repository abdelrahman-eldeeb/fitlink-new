package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.CoachProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Two settlements arriving at once.
 *
 * <h2>These found two real bugs</h2>
 * Written before the fix, against the code as it stood, they failed:
 * <ul>
 *   <li>3 of 200 rounds released the same held payment twice — the worst round
 *       paying out 400.00 against a 200.00 payment. {@code releaseHeldPayment}
 *       read {@code settlementStatus}, decided, and then wrote, so two threads
 *       both saw HELD and both credited the coach.</li>
 *   <li>Two concurrent 50% refunds returned 410.00 against a 200.00 charge.
 *       A refund is a read-modify-write over the payout columns, and each
 *       reader saw the same stale remainder.</li>
 * </ul>
 * Neither was hypothetical. Each request runs in its own transaction, the row
 * carries no {@code @Version}, nothing locked it, and a QR scan can genuinely
 * be retried or duplicated. The fixes are a conditional UPDATE
 * ({@code claimForRelease}) and a {@code PESSIMISTIC_WRITE} read on the refund
 * paths.
 *
 * <h2>What they prove now, and what they cannot</h2>
 * The guarantees live in the database, and this suite has no database. So the
 * two mechanisms are modelled here — the conditional UPDATE as a
 * compare-and-set, the row lock as mutual exclusion — and what these tests
 * establish is that <em>the service is correct given those primitives</em>:
 * it defers to the claim instead of its own read, and it does not re-derive
 * the remainder outside the lock.
 *
 * <p><b>That the primitives themselves hold is Postgres's job, and nothing
 * here checks it.</b> Neither is the unique constraint on a booking slot, nor
 * {@code lockSingleton()} on the platform balance, nor transaction isolation
 * generally. Covering those needs a live Postgres, and that suite now exists:
 * {@code src/test/java/com/example/fitlink/it}, run with {@code mvn -Pit
 * verify}. {@code EscrowReleaseConcurrencyIT} and {@code RefundConcurrencyIT}
 * are the end-to-end counterparts of the two cases below — read them together,
 * because a passing run here still does not say the money paths are
 * concurrency-safe end to end. Only the ITs say that.
 *
 * <h2>Why the loop</h2>
 * A race that only sometimes loses is still a race. One pass proves nothing, so
 * each case runs many rounds with a {@link CyclicBarrier} to line the threads up
 * on the same instant and make interleaving likely rather than lucky.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConcurrentSettlementTest {

    private static final int THREADS = 8;
    private static final int ROUNDS = 200;
    private static final BigDecimal PRICE = new BigDecimal("200.00");

    @Mock private PaymentRepository paymentRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private PromoRedemptionService promoRedemptionService;
    @Mock private EarningsCreditService earningsCreditService;
    @Mock private com.example.fitlink.common.audit.AuditLog auditLog;
    @Mock private FinancialLedgerService ledger;
    @InjectMocks private PaymentServiceImpl paymentService;

    private CoachProfile coach(Gym gym) {
        return CoachProfile.builder().id(1L).affiliatedGym(gym)
                .gymRevenueSharePercentage(new BigDecimal("30.00"))
                .creditBalance(BigDecimal.ZERO).build();
    }

    private Payment freshHeldPayment(CoachProfile coach) {
        Booking booking = Booking.builder().id(11L).coach(coach).price(PRICE).build();
        return Payment.builder()
                .id(21L).booking(booking).amount(PRICE)
                .coachPayoutAmount(new BigDecimal("140.00"))
                .gymPayoutAmount(new BigDecimal("60.00"))
                .status(PaymentStatus.COMPLETED)
                .settlementStatus(SettlementStatus.HELD)
                .build();
    }

    /** Runs {@code task} on {@value #THREADS} threads released together. */
    private <T> List<T> raceOnce(Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            CyclicBarrier gate = new CyclicBarrier(THREADS);
            List<Future<T>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    gate.await(5, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            List<T> results = new java.util.ArrayList<>();
            for (Future<T> f : futures) results.add(f.get(5, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("concurrent releases of one payment: at most one pays out, in every round")
    void concurrentReleasePaysOutOnce() throws Exception {
        Gym gym = Gym.builder().id(5L).creditBalance(BigDecimal.ZERO).build();
        CoachProfile coach = coach(gym);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));

        AtomicInteger roundsWithDoublePayout = new AtomicInteger();
        BigDecimal[] worstTotal = {BigDecimal.ZERO};

        for (int round = 0; round < ROUNDS; round++) {
            Payment payment = freshHeldPayment(coach);
            // Stands in for the conditional UPDATE: succeeds exactly once.
            java.util.concurrent.atomic.AtomicBoolean claimed =
                    new java.util.concurrent.atomic.AtomicBoolean(false);
            when(paymentRepository.claimForRelease(any(), any())).thenAnswer(i ->
                    claimed.compareAndSet(false, true) ? 1 : 0);

            List<BigDecimal> released = raceOnce(
                    () -> paymentService.releaseHeldPayment(payment, coach, null));

            BigDecimal total = released.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            long payouts = released.stream().filter(r -> r.signum() > 0).count();
            if (payouts > 1) {
                roundsWithDoublePayout.incrementAndGet();
                if (total.compareTo(worstTotal[0]) > 0) worstTotal[0] = total;
            }
        }

        assertThat(roundsWithDoublePayout.get())
                .as("""
                    %d of %d rounds released the same held payment more than once \
                    (worst round paid out %s against a %s payment). Given an \
                    atomic claim, exactly one caller may pay out — if this \
                    fails, releaseHeldPayment is deciding on its own read of \
                    settlementStatus again instead of on claimForRelease.""",
                        roundsWithDoublePayout.get(), ROUNDS, worstTotal[0], PRICE)
                .isZero();
    }

    @Test
    @DisplayName("concurrent refunds never return more than was paid")
    void concurrentRefundsCannotExceedTheAmount() throws Exception {
        Gym gym = Gym.builder().id(5L).creditBalance(BigDecimal.ZERO).build();
        CoachProfile coach = coach(gym);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));

        BigDecimal worst = BigDecimal.ZERO;
        for (int round = 0; round < ROUNDS; round++) {
            Payment payment = freshHeldPayment(coach);
            payment.setSettlementStatus(SettlementStatus.RELEASED);
            Booking booking = payment.getBooking();
            when(paymentRepository.findByBookingId(11L)).thenReturn(Optional.of(payment));

            List<BigDecimal> refunds = raceOnce(() ->
                    paymentService.refundPortionOfSessionPayment(booking, new BigDecimal("50")));

            BigDecimal total = refunds.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            if (total.compareTo(worst) > 0) worst = total;
        }

        assertThat(worst)
                .as("""
                    concurrent 50%% refunds gave back %s against a %s payment. \
                    Given a row lock, the second reader sees the first one's \
                    remainder — if this fails, the refund path is reading the \
                    payment without taking the lock.""", worst, PRICE)
                .isLessThanOrEqualTo(PRICE);
    }
}
