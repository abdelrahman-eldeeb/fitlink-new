package com.example.fitlink.it;

import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.provider.payment.MockPaymentProvider;
import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The four things brief §21 requires of a payment webhook, each with a test
 * that fails if it is removed.
 *
 * <p>Over real HTTP and unauthenticated, because that is what a gateway is: it
 * has no session and cannot be given one. Its only credential is the signature
 * over the body, which is why every case below is about what happens when that
 * signature, or what it protects, is not what it should be.
 *
 * <p>The provider is {@link MockPaymentProvider} — no money moves — but the
 * HMAC is genuine. A mock that accepted any callback would let all four
 * requirements be implemented wrongly and still pass.
 */
class PaymentWebhookIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("200.00");

    @Autowired private MockPaymentProvider provider;

    @Test
    @DisplayName("1 — an unsigned callback is refused and nothing is recorded")
    void unsignedIsRefused() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);

        HttpReply reply = postRaw(body(session.paymentId(), "evt-unsigned", PRICE), null);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("SIGNATURE");
        assertThat(eventsRecorded())
                .as("an unverified callback never reaches the handler, so it leaves no row")
                .isZero();
    }

    @Test
    @DisplayName("1 — a body altered after signing is refused")
    void tamperedBodyIsRefused() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);
        String honest = body(session.paymentId(), "evt-tamper", PRICE);
        String signature = provider.sign(honest.getBytes(StandardCharsets.UTF_8));

        // The signature of a 200.00 charge, presented with a 20000.00 one.
        String altered = body(session.paymentId(), "evt-tamper", new BigDecimal("20000.00"));

        assertThat(postRaw(altered, signature).status()).isEqualTo(400);
        assertThat(eventsRecorded()).isZero();
    }

    @Test
    @DisplayName("3 and 4 — a correctly signed callback whose amount is wrong is refused on its merits")
    void wrongAmountIsRejectedButAcknowledged() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);

        HttpReply reply = signedPost(body(session.paymentId(), "evt-amount", new BigDecimal("1.00")));

        assertThat(reply.status())
                .as("200: it is genuinely from the provider, so resending it will not help")
                .isEqualTo(200);
        assertThat(reply.body()).contains("REJECTED_AMOUNT");
        assertThat(outcomeOf("evt-amount")).isEqualTo("REJECTED_AMOUNT");
        assertThat(providerReferenceOn(session.paymentId()))
                .as("and nothing was stamped on the payment")
                .isNull();
    }

    @Test
    @DisplayName("4 — the wrong currency is refused even when the amount matches")
    void wrongCurrencyIsRejected() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);

        HttpReply reply = signedPost(bodyIn(session.paymentId(), "evt-currency", PRICE, "USD"));

        assertThat(reply.body()).contains("REJECTED_AMOUNT");
        assertThat(outcomeOf("evt-currency")).isEqualTo("REJECTED_AMOUNT");
    }

    @Test
    @DisplayName("2 — the same event delivered twice is handled once")
    void replayIsHandledOnce() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);
        String payload = body(session.paymentId(), "evt-replay", PRICE);

        HttpReply first = signedPost(payload);
        HttpReply replayed = signedPost(payload);

        assertThat(first.body()).contains("PROCESSED");
        assertThat(replayed.status())
                .as("200, because a gateway that gets an error resends forever")
                .isEqualTo(200);
        assertThat(replayed.body()).contains("DUPLICATE");
        assertThat(eventsRecorded())
                .as("one event id, one row — the unique index is the guard")
                .isEqualTo(1);
    }

    /**
     * Concurrent delivery, which is the case a sequential replay test cannot
     * reach. A gateway retrying while its first attempt is still in flight is
     * ordinary behaviour, not an attack.
     */
    @Test
    @DisplayName("2 — two simultaneous deliveries of one event still record it once")
    void concurrentReplayIsHandledOnce() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);
        String payload = body(session.paymentId(), "evt-race", PRICE);

        List<Attempt<HttpReply>> attempts = race(2, () -> signedPost(payload));

        assertThat(attempts).allSatisfy(a -> assertThat(a.value().status()).isEqualTo(200));
        assertThat(attempts.stream().filter(a -> a.value().body().contains("PROCESSED")))
                .as("exactly one delivery does the work")
                .hasSize(1);
        assertThat(eventsRecorded()).isEqualTo(1);
    }

    @Test
    @DisplayName("a good callback stamps the provider's reference and nothing else")
    void acceptedCallbackRecordsTheReference() {
        Fixtures.Session session = fixtures.paidSession(PRICE, SettlementStatus.HELD);

        assertThat(signedPost(body(session.paymentId(), "evt-good", PRICE)).body())
                .contains("PROCESSED");

        assertThat(providerReferenceOn(session.paymentId()))
                .isEqualTo(String.valueOf(session.paymentId()));
        assertThat(fixtures.platformBalance())
                .as("the webhook confirms a charge; it does not move money — see §6r")
                .isEqualByComparingTo(PRICE);
        assertThat(fixtures.coachBalance(session.coachProfileId()))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    // ── plumbing ─────────────────────────────────────────────────────────────

    private static String body(Long reference, String eventId, BigDecimal amount) {
        return bodyIn(reference, eventId, amount, "EGP");
    }

    private static String bodyIn(Long reference, String eventId, BigDecimal amount, String currency) {
        return "{\"eventId\":\"" + eventId + "\",\"reference\":\"" + reference
                + "\",\"paid\":true,\"amount\":\"" + amount + "\",\"currency\":\"" + currency + "\"}";
    }

    private HttpReply signedPost(String payload) {
        return postRaw(payload, provider.sign(payload.getBytes(StandardCharsets.UTF_8)));
    }

    /** Unauthenticated, like the real caller — no bearer token anywhere. */
    private HttpReply postRaw(String payload, String signature) {
        try {
            var builder = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + "/api/payments/webhook"))
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(payload));
            if (signature != null) {
                builder.header(MockPaymentProvider.SIGNATURE_HEADER, signature);
            }
            var response = java.net.http.HttpClient.newHttpClient().send(
                    builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(response.statusCode(), response.body());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Webhook request failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    private long eventsRecorded() {
        return jdbc.queryForObject("SELECT count(*) FROM provider_events", Long.class);
    }

    private String outcomeOf(String eventId) {
        return jdbc.queryForObject("SELECT outcome FROM provider_events WHERE event_id = ?",
                String.class, eventId);
    }

    private String providerReferenceOn(Long paymentId) {
        return jdbc.queryForObject("SELECT paymob_transaction_id FROM payments WHERE id = ?",
                String.class, paymentId);
    }
}
