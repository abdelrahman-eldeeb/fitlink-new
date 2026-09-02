package com.example.fitlink.provider.payment;

import java.math.BigDecimal;
import java.util.Map;

/**
 * The payment gateway — Paymob, when it exists.
 *
 * <h2>What this is not allowed to become</h2>
 * <b>The internal money model is the domain layer and this sits underneath
 * it.</b> {@code Payment}, the coach/gym split, the platform escrow,
 * {@code claimForRelease}, the refund row locks — none of that moves for a
 * provider, and Phase 4 verified its invariants. A provider takes money and
 * gives it back; deciding whose money it is afterwards is not its business and
 * must never leak into this interface.
 *
 * <p>Concretely: nothing here mentions a coach, a gym, a booking or a split. It
 * takes an amount and returns whether the amount moved.
 *
 * <h2>The four methods, and what each is for</h2>
 * <ul>
 *   <li>{@link #createPayment} — start a charge, get back where to send the
 *       client and a reference to remember it by.</li>
 *   <li>{@link #verifyPayment} — ask the provider, server to server, whether a
 *       charge actually completed. <b>This is the only trustworthy answer.</b>
 *       See below.</li>
 *   <li>{@link #refundPayment} — return money.</li>
 *   <li>{@link #parseWebhook} — turn a signed callback into a verified event,
 *       or refuse it.</li>
 * </ul>
 *
 * <h2>Never trust the browser</h2>
 * Every gateway redirects the client back with something like
 * {@code ?success=true}. It is a query parameter on a URL the client controls.
 * A payment counts when {@link #parseWebhook} accepts a signed callback, or
 * when {@link #verifyPayment} says so from the provider's own API — never
 * because a browser said so. Nothing in this application may take a URL
 * parameter as proof of payment, and there is deliberately no method here that
 * would let it.
 */
public interface PaymentProvider {

    /** Which gateway this is, for logging and for the readiness document. */
    String name();

    boolean isConfigured();

    /** Where to send the client, and the reference to store against the payment. */
    record CheckoutSession(String providerReference, String redirectUrl) {}

    /**
     * @param amount       what to charge
     * @param currency     ISO 4217. EGP everywhere in this product, passed
     *                     explicitly so the webhook can check it came back the
     *                     same — a gateway that charges 500 of the wrong
     *                     currency is a real failure mode
     * @param reference    the application's own id for this charge, echoed back
     *                     in the webhook
     * @param returnUrl    where the gateway sends the browser afterwards.
     *                     Cosmetic: arriving there proves nothing.
     */
    CheckoutSession createPayment(BigDecimal amount, String currency,
                                  String reference, String returnUrl);

    /** What the provider says about a charge, asked directly. */
    record PaymentStatus(boolean paid, BigDecimal amount, String currency) {}

    /**
     * Server-to-server truth. Used to settle a payment whose webhook never
     * arrived, and to double-check one that did.
     */
    PaymentStatus verifyPayment(String providerReference);

    /** @param amount a partial or full refund; the caller has already decided
     *                which, from the domain rules a provider knows nothing about */
    void refundPayment(String providerReference, BigDecimal amount);

    /**
     * A callback that has been verified as genuinely from the provider.
     *
     * @param eventId  the provider's own id for this event. <b>The idempotency
     *                 key for webhook handling</b> — a gateway will resend, and
     *                 resending must not settle twice.
     * @param providerReference which charge it is about
     * @param paid     whether the charge succeeded
     * @param amount   what the provider says was charged, to be checked against
     *                 what the application expected
     * @param currency likewise
     */
    record WebhookEvent(String eventId, String providerReference,
                        boolean paid, BigDecimal amount, String currency) {}

    /**
     * Verify a callback's signature and read it, or refuse it.
     *
     * <p><b>Takes the raw body, not a parsed object, and that is not
     * negotiable.</b> A signature is over bytes. Parsing and re-serialising
     * before checking it means the signature is verified against something the
     * sender never signed, which is how signature checks come to pass on
     * payloads that were tampered with.
     *
     * @throws WebhookVerificationException when the signature does not match,
     *         is absent, or the body is not something this provider sent. The
     *         caller answers 400 and settles nothing.
     */
    WebhookEvent parseWebhook(byte[] rawBody, Map<String, String> headers);

    /** A callback that is not from the provider, or has been altered. */
    class WebhookVerificationException extends RuntimeException {
        public WebhookVerificationException(String message) {
            super(message);
        }
    }

    class PaymentProviderException extends RuntimeException {
        public PaymentProviderException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
