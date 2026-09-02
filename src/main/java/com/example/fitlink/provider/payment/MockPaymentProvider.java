package com.example.fitlink.provider.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A gateway that takes no money, and signs its callbacks for real.
 *
 * <h2>Why the signing is genuine when nothing else is</h2>
 * The point of a mock here is not to pretend a charge happened — it is to let
 * the <em>webhook handling</em> be built and tested before a provider is
 * chosen, because that is where the security requirements live: signature
 * verification, amount and currency checks, idempotent handling, replay
 * protection. A mock that accepted any callback would let all four be written
 * wrong and still pass.
 *
 * <p>So {@link #parseWebhook} does an actual HMAC-SHA256 check, in constant
 * time, over the raw bytes. Swapping Paymob in later changes the algorithm and
 * the header name; it does not change whether the check exists or whether the
 * code around it was ever exercised.
 *
 * <h2>What it does pretend</h2>
 * Charges succeed. There is no failure simulation, no declined card, no 3-D
 * Secure step — every one of those is a guess about a gateway nobody has
 * chosen, and a guess baked into a mock becomes a test asserting fiction.
 *
 * <p>{@link #isConfigured()} is false. Nothing in this application should take
 * a mock charge as real, and the honest answer to "can this deployment take
 * payments" is no.
 */
public class MockPaymentProvider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(MockPaymentProvider.class);

    /** The header the mock signs into. Paymob's will be called something else. */
    public static final String SIGNATURE_HEADER = "X-Fitlink-Signature";

    private static final String HMAC = "HmacSHA256";

    /**
     * Shares the QR signing key rather than asking for one of its own.
     *
     * <p>A second secret in the local secrets file would be a second thing to
     * generate, forget, and have {@code ConfigPresenceCheck} start failing
     * over — for a provider that moves no money. A real provider brings its own
     * webhook secret, from the gateway's dashboard, and this goes away with it.
     */
    private final SecretKeySpec webhookKey;

    private record Charge(BigDecimal amount, String currency) {}

    private final Map<String, Charge> charges = new ConcurrentHashMap<>();

    public MockPaymentProvider(@Value("${fitlink.qr.signing-key:}") String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException(
                    "fitlink.qr.signing-key is not set; the mock payment provider signs its "
                    + "webhooks with it. ConfigPresenceCheck should have caught this first.");
        }
        this.webhookKey = new SecretKeySpec(
                java.util.Base64.getDecoder().decode(base64Key.trim()), HMAC);
    }

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public CheckoutSession createPayment(BigDecimal amount, String currency,
                                         String reference, String returnUrl) {
        String providerReference = "mock_" + UUID.randomUUID();
        charges.put(providerReference, new Charge(amount, currency));
        log.info("Mock payment provider issued {} for reference {} ({} {})",
                providerReference, reference, amount, currency);
        // Points back at the caller's own return URL. There is no hosted page
        // to send anyone to, and inventing one that 404s helps nobody.
        return new CheckoutSession(providerReference,
                returnUrl + (returnUrl.contains("?") ? "&" : "?") + "mockReference=" + providerReference);
    }

    @Override
    public PaymentStatus verifyPayment(String providerReference) {
        Charge charge = charges.get(providerReference);
        if (charge == null) {
            throw new PaymentProviderException("No mock charge " + providerReference, null);
        }
        return new PaymentStatus(true, charge.amount(), charge.currency());
    }

    @Override
    public void refundPayment(String providerReference, BigDecimal amount) {
        log.info("Mock payment provider refunded {} against {}", amount, providerReference);
    }

    @Override
    public WebhookEvent parseWebhook(byte[] rawBody, Map<String, String> headers) {
        String presented = header(headers, SIGNATURE_HEADER);
        if (presented == null || presented.isBlank()) {
            throw new WebhookVerificationException("No " + SIGNATURE_HEADER + " header.");
        }
        // Over the raw bytes, before anything parses them — see the interface.
        String expected = sign(rawBody);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                                   presented.getBytes(StandardCharsets.UTF_8))) {
            // isEqual, not equals: a byte-by-byte comparison that stops at the
            // first difference tells an attacker how much of their guess was
            // right, one request at a time.
            throw new WebhookVerificationException("Signature does not match.");
        }
        return read(new String(rawBody, StandardCharsets.UTF_8));
    }

    /**
     * The signature a caller must present. Exposed so a test — and, later,
     * whoever is developing against the mock — can produce a valid callback
     * without reimplementing the algorithm and getting it subtly different.
     */
    public String sign(byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(webhookKey);
            return HexFormat.of().formatHex(mac.doFinal(rawBody));
        } catch (Exception e) {
            throw new PaymentProviderException("Could not sign a mock webhook body", e);
        }
    }

    /**
     * A deliberately dumb reader for a deliberately flat payload:
     * {@code {"eventId":"…","reference":"…","paid":true,"amount":"200.00","currency":"EGP"}}.
     *
     * <p>Hand-parsed rather than run through Jackson because the shape is the
     * mock's own invention and giving it a DTO would imply a contract somebody
     * might build against. Paymob's payload has its own shape and its own
     * parser, in its own adapter.
     */
    private WebhookEvent read(String body) {
        try {
            return new WebhookEvent(
                    field(body, "eventId"),
                    field(body, "reference"),
                    Boolean.parseBoolean(field(body, "paid")),
                    new BigDecimal(field(body, "amount")),
                    field(body, "currency"));
        } catch (RuntimeException e) {
            // A body that is correctly signed but unreadable is still not
            // something to settle against.
            throw new WebhookVerificationException("Signed body is not a mock webhook payload.");
        }
    }

    private static String field(String body, String name) {
        var matcher = java.util.regex.Pattern
                .compile("\"" + name + "\"\\s*:\\s*\"?([^\",}]+)\"?")
                .matcher(body);
        if (!matcher.find()) throw new IllegalArgumentException("No field " + name);
        return matcher.group(1).trim();
    }

    /** Header names are case-insensitive; the map the caller built may not be. */
    private static String header(Map<String, String> headers, String name) {
        return headers.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }
}
