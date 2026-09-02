package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code Idempotency-Key}, over real HTTP.
 *
 * <p>These go through the running application rather than calling a service,
 * because the whole mechanism is a servlet filter: the fingerprint comes off
 * the raw request body and the replay comes off the captured response. A test
 * that called {@code IdempotencyService} directly would exercise none of that
 * and would pass with the filter unregistered.
 *
 * <p>The endpoint under test is package purchase — the one §0.1 B names as
 * already broken, where a double-tapped Buy button creates two packages and two
 * payments. §6n's client-row lock does not help here and was never meant to: it
 * refuses purchases the <em>rules</em> forbid, and it is the rules themselves
 * that make this particular case visible. The general guarantee is this one.
 */
class IdempotencyIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("750.00");

    @Test
    @DisplayName("the same key and the same body twice: one purchase, and the same response back")
    void replaysRatherThanRepeating() {
        Buyer buyer = buyer();

        HttpReply first = post(buyer.path(), buyer.token(), "key-alpha", buyer.body());
        HttpReply second = post(buyer.path(), buyer.token(), "key-alpha", buyer.body());

        assertThat(first.status()).as("201 Created, as this endpoint has always answered").isEqualTo(201);
        assertThat(second.status())
                .as("the stored status, replayed")
                .isEqualTo(first.status());
        assertThat(second.body())
                .as("byte for byte what the first attempt answered")
                .isEqualTo(first.body());
        assertThat(purchases(buyer.clientProfileId()))
                .as("and it happened once")
                .isEqualTo(1);
        assertThat(payments(buyer.clientProfileId())).isEqualTo(1);
    }

    @Test
    @DisplayName("the same key with a different body is refused, not silently replayed")
    void differentBodyUnderOneKeyIs422() {
        Buyer buyer = buyer();
        Long otherPackage = fixtures.coachPackage(fixtures.coach(), PRICE);

        assertThat(post(buyer.path(), buyer.token(), "key-beta", buyer.body()).status()).isEqualTo(201);

        HttpReply mismatched = post(buyer.path(), buyer.token(), "key-beta",
                purchaseBody(buyer.clientProfileId(), otherPackage));

        assertThat(mismatched.status())
                .as("handing back the first response would be answering a question nobody asked")
                .isEqualTo(422);
        assertThat(mismatched.body()).contains("different request");
        assertThat(purchases(buyer.clientProfileId())).isEqualTo(1);
    }

    @Test
    @DisplayName("two different keys are two different attempts")
    void differentKeysBothExecute() {
        Buyer buyer = buyer();

        assertThat(post(buyer.path(), buyer.token(), "key-one", buyer.body()).status()).isEqualTo(201);
        HttpReply second = post(buyer.path(), buyer.token(), "key-two", buyer.body());

        // The second is refused, but by the *business* rule — one active package
        // per coach — and not by idempotency. That distinction is the point:
        // a new key always means "do this again", and what happens then is the
        // domain's business.
        assertThat(second.status()).isEqualTo(409);
        assertThat(second.body()).contains("already have an active package");
    }

    @Test
    @DisplayName("no key at all leaves the endpoint exactly as it was")
    void absentKeyChangesNothing() {
        Buyer buyer = buyer();

        HttpReply reply = post(buyer.path(), buyer.token(), null, buyer.body());

        assertThat(reply.status()).isEqualTo(201);
        assertThat(purchases(buyer.clientProfileId())).isEqualTo(1);
        assertThat(keysStored())
                .as("nothing was claimed, so nothing was written")
                .isZero();
    }

    /**
     * The case the suite from §6m exists for: not "does a replay work" but
     * "what happens when both copies arrive at once".
     *
     * <p><b>The message is asserted, not just the status</b>, and that matters
     * more here than it looks. On this endpoint §6n's client-row lock already
     * turns a concurrent duplicate into a 409 — "you already have an active
     * package with this coach" — so a test that only counted statuses would
     * pass with idempotency removed entirely, for a reason that has nothing to
     * do with it. Checking *which* 409 came back is what makes this test about
     * the mechanism it is named after.
     */
    @Test
    @DisplayName("two simultaneous copies of one request: one 201, one 409, one purchase")
    void concurrentDuplicatesResolveToOneExecution() {
        Buyer buyer = buyer();

        List<Attempt<HttpReply>> attempts = race(2,
                () -> post(buyer.path(), buyer.token(), "key-race", buyer.body()));

        List<Integer> statuses = attempts.stream().map(a -> a.value().status()).sorted().toList();
        assertThat(statuses)
                .as("the loser is told the first copy is still running, not given a second purchase")
                .containsExactly(201, 409);
        assertThat(attempts.stream().map(a -> a.value()).filter(r -> r.status() == 409))
                .as("refused by idempotency, not by the one-package-per-coach rule underneath")
                .allSatisfy(r -> assertThat(r.body()).contains("already being processed"));
        assertThat(purchases(buyer.clientProfileId())).isEqualTo(1);
        assertThat(payments(buyer.clientProfileId())).isEqualTo(1);
    }

    // ── setup ────────────────────────────────────────────────────────────────

    private record Buyer(Long clientProfileId, String token, String body) {
        String path() { return "/api/client-packages/purchase"; }
    }

    private Buyer buyer() {
        Long clientProfileId = fixtures.client();
        Long coachPackageId = fixtures.coachPackage(fixtures.coach(), PRICE);
        return new Buyer(clientProfileId, fixtures.tokenForClient(clientProfileId),
                purchaseBody(clientProfileId, coachPackageId));
    }

    private static String purchaseBody(Long clientProfileId, Long coachPackageId) {
        return "{\"clientProfileId\":" + clientProfileId
                + ",\"coachPackageId\":" + coachPackageId
                + ",\"paymentMethod\":\"VISA\"}";
    }

    private long purchases(Long clientProfileId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM client_packages WHERE client_profile_id = ?",
                Long.class, clientProfileId);
    }

    private long payments(Long clientProfileId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE client_profile_id = ?",
                Long.class, clientProfileId);
    }

    private long keysStored() {
        return jdbc.queryForObject("SELECT count(*) FROM idempotency_keys", Long.class);
    }
}
