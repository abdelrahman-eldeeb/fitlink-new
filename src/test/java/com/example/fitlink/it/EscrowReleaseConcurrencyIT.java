package com.example.fitlink.it;

import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test 1 — two scans releasing the same held payment.
 *
 * <p>The guard is {@code PaymentRepository.claimForRelease}, a conditional
 * UPDATE: the database evaluates "is it still HELD?" inside the same statement
 * that flips it, so exactly one caller gets a 1 back. The status check at the
 * top of {@code releaseHeldPayment} is a courtesy, not the guard — deciding on
 * that check is precisely the bug that was fixed in §6i, which paid a coach
 * 400.00 against a 200.00 payment.
 *
 * <p><b>Verified able to fail.</b> Replace the {@code claimForRelease} call in
 * {@code PaymentServiceImpl.releaseHeldPayment} with a read-then-write —
 * {@code payment.setSettlementStatus(RELEASED); paymentRepository.save(payment);}
 * and no {@code == 0} early return — and this test pays the coach out once per
 * thread and leaves escrow deep in the negative.
 */
class EscrowReleaseConcurrencyIT extends IntegrationTestBase {

    private static final int THREADS = 8;
    private static final BigDecimal PRICE = new BigDecimal("200.00");

    @Autowired private PaymentService paymentService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private CoachProfileRepository coachProfileRepository;

    @Test
    @DisplayName("eight simultaneous releases of one held payment pay out exactly once")
    void releasesOnce() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);
        assertThat(fixtures.platformBalance()).isEqualByComparingTo(PRICE);

        List<Attempt<BigDecimal>> attempts = race(THREADS, () -> inTransaction(() -> {
            Payment payment = paymentRepository.findById(session.paymentId()).orElseThrow();
            CoachProfile coach = coachProfileRepository.findById(session.coachProfileId()).orElseThrow();
            return paymentService.releaseHeldPayment(payment, coach, null);
        }));

        // Nobody fails: a loser is told "nothing was held", which is true.
        assertThat(successes(attempts)).isEqualTo(THREADS);

        BigDecimal totalReleased = attempts.stream()
                .map(Attempt::value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalReleased)
                .as("the payment is worth 200.00 however many scans arrive at once")
                .isEqualByComparingTo(PRICE);

        assertThat(attempts.stream().filter(a -> a.value().signum() > 0))
                .as("exactly one caller wins the claim")
                .hasSize(1);

        assertThat(fixtures.coachBalance(session.coachProfileId()))
                .as("the coach is paid the payment, not a multiple of it")
                .isEqualByComparingTo(PRICE);
        assertThat(fixtures.platformBalance())
                .as("escrow gave up exactly what it was holding")
                .isEqualByComparingTo(BigDecimal.ZERO);

        Payment settled = paymentRepository.findById(session.paymentId()).orElseThrow();
        assertThat(settled.getSettlementStatus()).isEqualTo(SettlementStatus.RELEASED);
        assertThat(settled.getReleasedAt()).isNotNull();
    }
}
