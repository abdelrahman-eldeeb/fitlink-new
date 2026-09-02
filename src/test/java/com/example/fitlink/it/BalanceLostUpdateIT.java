package com.example.fitlink.it;

import com.example.fitlink.gym.model.Gym;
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
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Money conserved per <em>balance</em>, not merely per payment.
 *
 * <p>HANDOFF §0.2a 2. {@code EarningsCreditService.creditCoach} and its three
 * siblings are a plain read-modify-write on an entity the caller loaded, with
 * no row lock and no {@code @Version} — the only {@code @Version} in the
 * application is on {@code QrCredential}. Two payments settling for one coach
 * at the same moment both read the same starting balance, and one credit is
 * silently lost.
 *
 * <p>The tell that this is an oversight rather than a decision is in the same
 * file: {@code movePlatform} takes {@code lockSingleton()} and its javadoc says
 * why — "without it the balance is a lost-update waiting to happen". The
 * platform's balance got the lock. The coach's and the gym's, which hold money
 * somebody actually withdraws, did not.
 *
 * <h2>Why the existing suite could not catch this</h2>
 * {@link EscrowReleaseConcurrencyIT} races eight releases of <b>one</b> payment,
 * and what makes it pass is {@code claimForRelease} — a conditional UPDATE on
 * the <b>payment row</b>. Two <em>different</em> payments never contend for that
 * row, so nothing serialises them. The suite proves money is conserved per
 * payment; nothing proved it was conserved per balance. Hence
 * {@link Fixtures#paidSessionFor}, which is the only way to get two payments
 * into one balance.
 *
 * <p><b>Verified able to fail.</b> Revert {@code EarningsCreditService} to
 * {@code coach.setCreditBalance(coach.getCreditBalance().add(amount))} on a
 * caller-supplied entity and {@code twoPaymentsOneCoach} loses a credit.
 */
class BalanceLostUpdateIT extends IntegrationTestBase {

    private static final BigDecimal EACH = new BigDecimal("200.00");

    @Autowired private PaymentService paymentService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private CoachProfileRepository coachProfileRepository;

    @Test
    @DisplayName("two held payments for one coach, released at once: the coach is paid both")
    void twoPaymentsOneCoach() {
        Long coachId = fixtures.coach();
        Fixtures.Session first  = fixtures.paidSessionFor(coachId, EACH, SettlementStatus.HELD, LocalTime.of(9, 0));
        Fixtures.Session second = fixtures.paidSessionFor(coachId, EACH, SettlementStatus.HELD, LocalTime.of(15, 0));

        assertThat(fixtures.coachBalance(coachId))
                .as("nothing paid out yet — both are in escrow")
                .isEqualByComparingTo(BigDecimal.ZERO);

        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        List<Attempt<BigDecimal>> attempts = race(2, () -> {
            Long paymentId = turn.getAndIncrement() == 0 ? first.paymentId() : second.paymentId();
            return inTransaction(() -> {
                Payment payment = paymentRepository.findById(paymentId).orElseThrow();
                CoachProfile coach = coachProfileRepository.findById(coachId).orElseThrow();
                return paymentService.releaseHeldPayment(payment, coach, null);
            });
        });

        assertThat(successes(attempts))
                .as("both releases are legitimate — they are different payments")
                .isEqualTo(2);
        assertThat(fixtures.coachBalance(coachId))
                .as("BOTH payments landed. A lost update shows up here as 200.00, "
                    + "one credit having overwritten the other")
                .isEqualByComparingTo(EACH.add(EACH));
        assertThat(fixtures.platformBalance())
                .as("and escrow is empty, so the money is not double-counted")
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    /**
     * The gym half of the same primitive. A gym-led class credits the gym on
     * every registration, so a popular class settling at once is the realistic
     * shape of this one.
     */
    @Test
    @DisplayName("two credits to one gym at once: the gym is paid both")
    void twoCreditsOneGym() {
        Long gymId = fixtures.gym();

        List<Attempt<Void>> attempts = race(2, () -> inTransaction(() -> {
            Gym gym = gymRepository().findById(gymId).orElseThrow();
            earningsCreditService().creditGym(gym, EACH, "an integration test");
            return null;
        }));

        assertThat(successes(attempts)).isEqualTo(2);
        assertThat(gymBalance(gymId))
                .as("a lost update shows up here as 200.00")
                .isEqualByComparingTo(EACH.add(EACH));
    }

    /**
     * The other half of §0.2a 2: "pay out everything" computes the new balance
     * FROM the old one, so no atomic delta can express it and only a lock will
     * do. Two concurrent cash-outs each read the full balance and each pay it
     * out — the client of this bug is a coach withdrawing twice.
     */
    @Test
    @DisplayName("two simultaneous cash-outs of one coach's credit pay out once")
    void redeemPaysOutOnce() {
        Long coachId = fixtures.coach();
        inTransaction(() -> earningsCreditService.creditCoach(
                coachProfileRepository.findById(coachId).orElseThrow(),
                new BigDecimal("400.00"), "an integration test"));

        List<Attempt<Object>> attempts = race(2, () -> inTransaction(() ->
                (Object) penaltyService.redeemCoachCredit(coachId)));

        assertThat(successes(attempts))
                .as("the second finds nothing left to redeem")
                .isEqualTo(1);
        assertThat(fixtures.coachBalance(coachId)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    /** §0.2a 4 — points are not money but they buy real perks. */
    @Test
    @DisplayName("two loyalty awards landing at once both count")
    void twoAwardsOneClient() {
        Long clientId = fixtures.client();

        List<Attempt<Void>> attempts = race(2, () -> inTransaction(() -> {
            loyaltyPointsService.awardForCompletedBooking(clientId);
            return null;
        }));

        assertThat(successes(attempts)).isEqualTo(2);
        assertThat(fixtures.loyaltyPoints(clientId))
                .as("5 + 5; a lost update shows up here as 5")
                .isEqualTo(10);
    }

    @Autowired private com.example.fitlink.penalty.service.PenaltyService penaltyService;
    @Autowired private com.example.fitlink.loyalty.service.LoyaltyPointsService loyaltyPointsService;
    @Autowired private com.example.fitlink.gym.repository.GymRepository gymRepository;
    @Autowired private com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;

    private com.example.fitlink.gym.repository.GymRepository gymRepository() { return gymRepository; }
    private com.example.fitlink.payment.service.EarningsCreditService earningsCreditService() { return earningsCreditService; }

    private BigDecimal gymBalance(Long gymId) {
        return jdbc.queryForObject(
                "SELECT credit_balance FROM gyms WHERE id = ?", BigDecimal.class, gymId);
    }
}
