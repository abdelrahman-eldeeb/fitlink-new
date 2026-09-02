package com.example.fitlink.loyalty.service;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Loyalty points cannot be spent twice, and a perk's limit holds under load.
 *
 * <p>HANDOFF §0.2a 4. {@code LoyaltyPerkServiceImpl.redeem} read the client's
 * points, compared them to the perk's cost, and wrote the difference back — no
 * lock, so a client holding exactly one perk's worth could redeem it twice at
 * once and go negative. The perk's own {@code redemptionLimit} was the same
 * count-then-insert, with nothing in the schema to catch the loser.
 *
 * <p><b>Why this test lives here rather than in {@code com.example.fitlink.it}
 * with its siblings.</b> {@code redeem} is package-private — its controller is
 * the second class in the same file, so it never needed to be public. Widening
 * production API purely so a test in another package could reach it would be
 * the tail wagging the dog, so the test comes to the package instead. Failsafe
 * matches {@code **}{@code /*IT.java} anywhere, so it still runs with the rest.
 *
 * <p><b>Verified able to fail, and which test proves which lock matters.</b>
 * Removing the CLIENT lock breaks only
 * {@code pointsCannotBeSpentAcrossTwoPerks} — the other two contend for one
 * perk row and are serialised by the perk lock whatever the client lock does.
 * Removing the PERK lock breaks {@code redemptionLimitHolds}. Both were
 * confirmed by reverting; the first was a surprise, and is why the two-perk
 * test exists at all.
 */
class LoyaltyPerkRedemptionIT extends IntegrationTestBase {

    @Autowired private LoyaltyPerkServiceImpl loyaltyPerkService;

    @Test
    @DisplayName("a client with exactly one perk's worth of points cannot redeem twice")
    void pointsCannotBeSpentTwice() {
        Long clientId = fixtures.client();
        Long perkId = fixtures.loyaltyPerk(100, null);
        fixtures.points(clientId, 100);

        List<Attempt<Object>> attempts = race(2, () -> inTransaction(() ->
                (Object) loyaltyPerkService.redeem(perkId, clientId)));

        assertThat(successes(attempts))
                .as("the second is told there are not enough points")
                .isEqualTo(1);
        assertThat(fixtures.loyaltyPoints(clientId))
                .as("spent once, and never driven negative — negative is what a lost update looks like")
                .isEqualTo(0);
    }

    /**
     * The test that actually earns the client lock.
     *
     * <p>{@link #pointsCannotBeSpentTwice} does not: both of its redemptions
     * contend for the same PERK row, so the perk lock alone serialises them and
     * the test stays green with the client lock removed. Verified, not assumed —
     * which is the only reason this second test exists.
     *
     * <p>Two DIFFERENT perks take two different perk locks, so nothing serialises
     * them but the client's own row. This is the case where a client holding one
     * perk's worth of points spends it twice and finishes on a negative balance.
     */
    @Test
    @DisplayName("one client redeeming two different perks at once spends their points once")
    void pointsCannotBeSpentAcrossTwoPerks() {
        Long clientId = fixtures.client();
        Long perkA = fixtures.loyaltyPerk(100, null);
        Long perkB = fixtures.loyaltyPerk(100, null);
        fixtures.points(clientId, 100);   // enough for exactly one

        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        List<Attempt<Object>> attempts = race(2, () -> {
            Long perkId = turn.getAndIncrement() == 0 ? perkA : perkB;
            return inTransaction(() -> (Object) loyaltyPerkService.redeem(perkId, clientId));
        });

        assertThat(successes(attempts))
                .as("the second finds the points gone, having waited for the first to commit")
                .isEqualTo(1);
        assertThat(fixtures.loyaltyPoints(clientId))
                .as("100 spent once. Without the client lock this is -100: "
                    + "two perks handed out for one perk's worth of points")
                .isEqualTo(0);
    }

    @Test
    @DisplayName("a perk limited to one redemption is redeemed once, by two clients at once")
    void redemptionLimitHolds() {
        Long perkId = fixtures.loyaltyPerk(10, 1);
        Long clientA = fixtures.client();
        Long clientB = fixtures.client();
        fixtures.points(clientA, 100);
        fixtures.points(clientB, 100);

        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        List<Attempt<Object>> attempts = race(2, () -> {
            Long clientId = turn.getAndIncrement() == 0 ? clientA : clientB;
            return inTransaction(() -> (Object) loyaltyPerkService.redeem(perkId, clientId));
        });

        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(fixtures.loyaltyPoints(clientA) + fixtures.loyaltyPoints(clientB))
                .as("200 minus one 10-point redemption")
                .isEqualTo(190);
    }
}
