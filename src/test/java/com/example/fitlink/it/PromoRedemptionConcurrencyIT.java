package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A promo code's limits, against two callers at once.
 *
 * <p>HANDOFF §0.2a 5. {@code single_use} was enforced by
 * {@code existsByPromoCodeId(...)} followed by an insert, and
 * {@code promo_code_redemptions} carried a primary key, two foreign keys and no
 * unique constraint of any kind — so nothing, in the service or in the schema,
 * stopped two concurrent redemptions from both counting zero and both
 * inserting. This is the same shape as {@link DuplicatePurchaseConcurrencyIT},
 * in a table nobody had put through it.
 *
 * <p>The fix is a lock on the promo code's own row
 * ({@code PromoCodeRepository.findByIdForUpdate}) rather than a unique index,
 * because phase_ap also introduces "at most N" caps and an index can only say
 * "at most 1". Locking the code is the same move
 * {@code EarningsCreditService.movePlatform} makes on the money balance.
 *
 * <p>phase_ap also closed a second hole that needed no race at all: there was
 * no per-client cap, so a code that was not single-use could be redeemed by the
 * same client on every booking they ever made, forever.
 *
 * <p><b>Verified able to fail.</b> Drop the {@code findByIdForUpdate} re-read
 * at the top of {@code PromoRedemptionServiceImpl.redeem} and both race tests
 * redeem twice. Done once.
 */
class PromoRedemptionConcurrencyIT extends IntegrationTestBase {

    private static final BigDecimal AMOUNT   = new BigDecimal("500.00");
    private static final BigDecimal DISCOUNT = new BigDecimal("50.00");

    @Autowired private PromoRedemptionService promoRedemptionService;

    @Test
    @DisplayName("two clients redeeming one single-use code at once: it is used once")
    void singleUseCodeSurvivesARace() {
        String code = fixtures.promoCode(DISCOUNT, true, null);
        Long clientA = fixtures.client();
        Long clientB = fixtures.client();

        java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
        List<Attempt<BigDecimal>> attempts = race(2, () -> {
            Long clientId = turn.getAndIncrement() == 0 ? clientA : clientB;
            return inTransaction(() -> promoRedemptionService.redeem(
                    code, clientId, PromoContextType.BOOKING, 1L, null, null, AMOUNT));
        });

        assertThat(successes(attempts))
                .as("the loser is told the code has already been used")
                .isEqualTo(1);
        assertThat(fixtures.promoRedemptionCount(code))
                .as("one discount given, one row written")
                .isEqualTo(1);
    }

    /**
     * The same client twice, which is the case a per-client cap exists for and
     * the one a global single-use flag cannot express.
     */
    @Test
    @DisplayName("one client redeeming a reusable code twice at once: the cap still holds")
    void perClientCapSurvivesARace() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long clientId = fixtures.client();

        List<Attempt<BigDecimal>> attempts = race(2, () -> inTransaction(() ->
                promoRedemptionService.redeem(
                        code, clientId, PromoContextType.BOOKING, 1L, null, null, AMOUNT)));

        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(fixtures.promoRedemptionCount(code)).isEqualTo(1);
    }

    @Test
    @DisplayName("a reusable code with a per-client cap refuses the same client's second try")
    void perClientCapIsEnforcedSequentially() {
        String code = fixtures.promoCode(DISCOUNT, false, 1);
        Long clientId = fixtures.client();

        BigDecimal first = inTransaction(() -> promoRedemptionService.redeem(
                code, clientId, PromoContextType.BOOKING, 1L, null, null, AMOUNT));
        assertThat(first).isEqualByComparingTo(AMOUNT.subtract(DISCOUNT));

        assertThatThrownBy(() -> inTransaction(() -> promoRedemptionService.redeem(
                code, clientId, PromoContextType.BOOKING, 2L, null, null, AMOUNT)))
                .hasMessageContaining("already used this promo code");
    }

    /**
     * Before phase_ap this was the default and there was no way to express
     * anything else: null means the admin genuinely wants a repeatable code.
     */
    @Test
    @DisplayName("a code with no per-client cap is still repeatable")
    void uncappedCodeStaysRepeatable() {
        String code = fixtures.promoCode(DISCOUNT, false, null);
        Long clientId = fixtures.client();

        inTransaction(() -> promoRedemptionService.redeem(
                code, clientId, PromoContextType.BOOKING, 1L, null, null, AMOUNT));
        inTransaction(() -> promoRedemptionService.redeem(
                code, clientId, PromoContextType.BOOKING, 2L, null, null, AMOUNT));

        assertThat(fixtures.promoRedemptionCount(code)).isEqualTo(2);
    }
}
