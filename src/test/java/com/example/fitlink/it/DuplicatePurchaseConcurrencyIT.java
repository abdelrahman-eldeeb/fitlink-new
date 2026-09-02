package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.membership.dto.MembershipDtos.ClientMembershipResponse;
import com.example.fitlink.membership.dto.MembershipDtos.PurchaseMembershipRequest;
import com.example.fitlink.membership.service.ClientMembershipService;
import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.service.ClientPackageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two purchases racing, for rules no constraint can hold.
 *
 * <p>Three "you already have one of these" rules govern buying:
 * one active package per coach, one active package-or-membership per gym, and
 * — across the two tables — a package and a membership at the same gym block
 * each other. All three were implemented, all three were count-then-insert, and
 * <b>there is no unique constraint on {@code client_packages} or
 * {@code client_memberships}</b> to catch what slips through. Nor could there
 * be: "active" depends on expiry, on sessions remaining and on bookings already
 * made, which is a query rather than a predicate an index can hold.
 *
 * <p>A double-tapped Buy button was enough. Two requests each counted zero,
 * each bought, and the client ended up holding two packages with one coach and
 * charged twice. The fix is
 * {@code ClientProfileRepository.findByIdForUpdate} — the buying client's own
 * row, locked before the rule is evaluated and held to commit — taken by both
 * purchase paths so they queue against each other as well as themselves.
 *
 * <p><b>Verified able to fail.</b> Put {@code findById} back at the top of
 * {@code ClientPackageServiceImpl.purchase} and the first test buys twice; do
 * the same in {@code ClientMembershipServiceImpl.purchase} and the third buys a
 * package and a membership at one gym at once.
 */
class DuplicatePurchaseConcurrencyIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("500.00");

    @Autowired private ClientPackageService clientPackageService;
    @Autowired private ClientMembershipService clientMembershipService;

    @Test
    @DisplayName("two simultaneous purchases of one coach's package leave the client with one")
    void onePackagePerCoach() {
        Long clientId = fixtures.client();
        Long coachId = fixtures.coach();
        Long packageId = fixtures.coachPackage(coachId, PRICE);

        List<Attempt<ClientPackageResponse>> attempts = race(2, () -> inTransaction(() ->
                clientPackageService.purchase(
                        new PurchasePackageRequest(clientId, packageId, null, false, "VISA"))));

        assertThat(successes(attempts))
                .as("the second is told they already have an active package with this coach")
                .isEqualTo(1);
        assertThat(countRows("client_packages", clientId)).isEqualTo(1);
        assertThat(paymentsFor(clientId))
                .as("one purchase, one charge")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("two simultaneous membership purchases at one gym leave the client with one")
    void oneMembershipPerGym() {
        Long clientId = fixtures.client();
        Long gymId = fixtures.gym();
        Long tierId = fixtures.membershipTier(gymId, PRICE);

        List<Attempt<ClientMembershipResponse>> attempts = race(2, () -> inTransaction(() ->
                clientMembershipService.purchase(
                        new PurchaseMembershipRequest(clientId, tierId, null, "VISA"))));

        assertThat(successes(attempts)).isEqualTo(1);
        assertThat(countRows("client_memberships", clientId)).isEqualTo(1);
        assertThat(fixtures.platformBalance())
                .as("escrow holds one membership fee, not two")
                .isEqualByComparingTo(PRICE);
    }

    /**
     * The cross-table case, and the reason both paths take the <em>same</em>
     * lock. A per-table guard on each would let these two through: neither is
     * a duplicate of anything in its own table.
     */
    @Test
    @DisplayName("a package and a membership bought at one gym at the same instant: only one lands")
    void onePurchasePerGymAcrossBothTables() {
        Long clientId = fixtures.client();
        Long gymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        Long packageId = fixtures.coachPackage(coachId, PRICE);
        Long tierId = fixtures.membershipTier(gymId, PRICE);

        AtomicInteger turn = new AtomicInteger();
        List<Attempt<Object>> attempts = race(2, () -> {
            boolean buyPackage = turn.getAndIncrement() == 0;
            return inTransaction(() -> buyPackage
                    ? clientPackageService.purchase(
                            new PurchasePackageRequest(clientId, packageId, null, false, "VISA"))
                    : clientMembershipService.purchase(
                            new PurchaseMembershipRequest(clientId, tierId, null, "VISA")));
        });

        assertThat(successes(attempts))
                .as("one live purchase per gym, whichever table it lands in")
                .isEqualTo(1);
        assertThat(countRows("client_packages", clientId) + countRows("client_memberships", clientId))
                .isEqualTo(1);
    }

    private long countRows(String table, Long clientProfileId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE client_profile_id = ?",
                Long.class, clientProfileId);
    }

    private long paymentsFor(Long clientProfileId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE client_profile_id = ?",
                Long.class, clientProfileId);
    }
}
