package com.example.fitlink.provider.payment;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/**
 * The four things a payment webhook has to do before it is believed.
 *
 * <p>Brief §21, and the list is short enough to check against the code:
 *
 * <ol>
 *   <li><b>Signature verification</b> — {@link PaymentProvider#parseWebhook},
 *       over the raw bytes. An unsigned or wrongly-signed callback never
 *       reaches this class.</li>
 *   <li><b>Replay protection and idempotent handling</b> — the insert into
 *       {@code provider_events} is the claim. A gateway resending, or somebody
 *       replaying a captured callback, collides on
 *       {@code uq_provider_events_provider_event} and is answered without
 *       acting twice.</li>
 *   <li><b>Amount verification</b> — against what this application recorded,
 *       not against what the callback says it should be. A callback that
 *       asserts its own correctness verifies nothing.</li>
 *   <li><b>Currency verification</b> — likewise. A gateway that charges 500 of
 *       the wrong currency is a real failure mode and a silent one.</li>
 * </ol>
 *
 * <h2>What this deliberately does not do</h2>
 * It does not move money. The money model records a payment when the client
 * buys, splits it then, and holds it in escrow until the QR scan — Phase 4
 * built that and verified its invariants, and a gateway confirming a charge
 * does not change whose money it is. What the webhook adds is confirmation that
 * the charge the application already recorded really happened at the gateway,
 * and the provider's reference for it.
 *
 * <p>Making purchases gateway-first — no {@code Payment} row until the webhook
 * arrives — is a coherent alternative and a much larger change. It should be
 * decided deliberately when Paymob is wired, not arrived at by having a webhook
 * quietly start creating payments. See PAYMENT_INTEGRATION_READINESS.md.
 */
@Service
@RequiredArgsConstructor
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    private final PaymentProvider provider;
    private final WebhookEventStore store;
    private final PaymentRepository payments;
    private final AuditLog auditLog;
    private final com.example.fitlink.token.service.TokenPurchaseService tokenPurchases;

    /** The only currency this product sells in. A callback in anything else is
     *  wrong however well signed it is. */
    @Value("${fitlink.payments.currency:EGP}")
    private String expectedCurrency;

    /** What the endpoint should answer. */
    public sealed interface Result {
        /** Verified and acted on, or verified and deliberately not — either
         *  way the provider should stop resending, so both are 200. */
        record Accepted(ProviderEvent.Outcome outcome) implements Result {}
        /** Seen before. Also 200: a gateway that gets an error will resend
         *  forever, and the correct answer to "I already handled this" is
         *  success. */
        record AlreadyHandled() implements Result {}
    }

    /**
     * @param rawBody the untouched request body — the signature is over these
     *                bytes and nothing else
     */
    public Result handle(byte[] rawBody, Map<String, String> headers) {
        // 1. Signature. Throws WebhookVerificationException, which the
        //    controller turns into a 400; nothing below runs for a callback
        //    that is not provably the provider's.
        PaymentProvider.WebhookEvent event = provider.parseWebhook(rawBody, headers);

        // A Token purchase (phase_bu) is the one thing a callback credits: it is
        // gateway-first, so the charge confirmed here is what makes it PAID.
        var tokenPurchase = tokenPurchases.findByReference(event.providerReference());
        if (tokenPurchase.isPresent()) return handleTokenPurchase(event, tokenPurchase.get(), rawBody);

        // 3 and 4, before anything is written: what does this callback claim,
        // and does it match what this application expected?
        Decision decision = decide(event);

        ProviderEvent record = ProviderEvent.builder()
                .provider(provider.name())
                .eventId(event.eventId())
                .providerReference(event.providerReference())
                .payloadSha256(sha256(rawBody))
                .outcome(decision.outcome())
                .detail(decision.detail())
                .build();

        // 2. Replay and duplicate delivery, in one claim, committed together
        // with the write it authorises.
        try {
            store.record(record, decision.payment(), event.providerReference());
        } catch (DataIntegrityViolationException alreadySeen) {
            // Caught outside the transaction that failed — the same trap
            // IdempotencyStore.claim documents: a constraint violation marks
            // its transaction rollback-only, so it cannot be handled inside.
            log.info("Webhook {} from {} was already handled; ignoring the repeat.",
                    event.eventId(), provider.name());
            return new Result.AlreadyHandled();
        }

        auditLog.record("payment.webhook",
                "provider", provider.name(),
                "eventId", event.eventId(),
                "reference", event.providerReference(),
                "outcome", decision.outcome());
        return new Result.Accepted(decision.outcome());
    }

    /** Signature already checked; amount and currency against the purchase, then
     *  the event and the credit commit together (WebhookEventStore). */
    private Result handleTokenPurchase(PaymentProvider.WebhookEvent event,
                                       com.example.fitlink.token.model.TokenPurchase purchase, byte[] rawBody) {
        ProviderEvent.Outcome outcome;
        String detail = null;
        if (!event.paid()) {
            outcome = ProviderEvent.Outcome.IGNORED_NOT_PAID;
            detail = "The provider reported the charge did not succeed.";
        } else if ((detail = tokenPurchases.mismatch(purchase, event.amount(), event.currency())) != null) {
            outcome = ProviderEvent.Outcome.REJECTED_AMOUNT;
        } else {
            outcome = ProviderEvent.Outcome.PROCESSED;
        }
        ProviderEvent record = ProviderEvent.builder()
                .provider(provider.name())
                .eventId(event.eventId())
                .providerReference(event.providerReference())
                .payloadSha256(sha256(rawBody))
                .outcome(outcome)
                .detail(detail)
                .build();
        try {
            store.recordTokenPurchase(record,
                    outcome == ProviderEvent.Outcome.PROCESSED ? purchase.getId() : null);
        } catch (DataIntegrityViolationException alreadySeen) {
            log.info("Webhook {} from {} was already handled; ignoring the repeat.",
                    event.eventId(), provider.name());
            return new Result.AlreadyHandled();
        }
        auditLog.record("payment.webhook",
                "provider", provider.name(),
                "eventId", event.eventId(),
                "reference", event.providerReference(),
                "tokenPurchaseId", purchase.getId(),
                "outcome", outcome);
        return new Result.Accepted(outcome);
    }

    private record Decision(ProviderEvent.Outcome outcome, String detail, Payment payment) {}

    /** 3 and 4: the charge is only believed if it matches what we expected. */
    private Decision decide(PaymentProvider.WebhookEvent event) {
        if (!event.paid()) {
            return new Decision(ProviderEvent.Outcome.IGNORED_NOT_PAID,
                    "The provider reported the charge did not succeed.", null);
        }

        Payment payment = resolvePayment(event.providerReference());
        if (payment == null) {
            // Not necessarily an attack: a callback for another environment's
            // reference looks exactly like this. Recorded either way.
            return new Decision(ProviderEvent.Outcome.REJECTED_NO_MATCH,
                    "No payment in this application matches reference "
                    + event.providerReference() + ".", null);
        }

        if (!expectedCurrency.equalsIgnoreCase(event.currency())) {
            return new Decision(ProviderEvent.Outcome.REJECTED_AMOUNT,
                    "Currency " + event.currency() + " does not match the expected "
                    + expectedCurrency + ".", null);
        }

        // compareTo, not equals: BigDecimal.equals is false for 200 vs 200.00,
        // and a gateway is entitled to send either.
        if (event.amount() == null || payment.getAmount().compareTo(event.amount()) != 0) {
            return new Decision(ProviderEvent.Outcome.REJECTED_AMOUNT,
                    "Provider charged " + event.amount() + " but this payment is "
                    + payment.getAmount() + ".", null);
        }

        return new Decision(ProviderEvent.Outcome.PROCESSED, null, payment);
    }

    /**
     * Which payment a provider reference is about.
     *
     * <p>The reference this application hands the gateway is the payment's own
     * id, so this is a lookup and not a guess. A real adapter may need to carry
     * a richer reference; that is the adapter's problem, and this is where it
     * gets solved.
     */
    private Payment resolvePayment(String providerReference) {
        if (providerReference == null) return null;
        try {
            return payments.findById(Long.parseLong(providerReference.trim())).orElse(null);
        } catch (NumberFormatException notOurs) {
            return null;
        }
    }

    private static String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
