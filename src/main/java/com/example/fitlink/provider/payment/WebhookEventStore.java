package com.example.fitlink.provider.payment;

import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactional half of webhook handling, on its own bean.
 *
 * <p><b>Not a method on {@code PaymentWebhookService}, and that is not a
 * layering preference.</b> Spring's {@code @Transactional} is applied by a
 * proxy, so an annotated method a class calls on itself never crosses the proxy
 * and runs with no transaction at all. The claim and the write have to commit
 * or roll back together — that is what stops a replay half-applying — so the
 * transactional boundary has to be reachable from outside the object that wants
 * it. The same reason {@code QrSettlementService.consumeAndSettle} lives where
 * it does.
 */
@Service
@RequiredArgsConstructor
public class WebhookEventStore {

    private final ProviderEventRepository events;
    private final PaymentRepository payments;
    private final com.example.fitlink.token.service.TokenPurchaseService tokenPurchases;

    /**
     * Record the event and, if it was accepted, stamp the provider's reference
     * on the payment.
     *
     * @throws org.springframework.dao.DataIntegrityViolationException when this
     *         provider has already sent this event id — the caller catches it
     *         <em>outside</em> this transaction, because a constraint violation
     *         leaves the transaction rollback-only and unusable
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(ProviderEvent event, Payment confirmed, String providerReference) {
        // saveAndFlush so the unique index rules now, before the payment below
        // is touched — a duplicate must not get as far as writing anything.
        events.saveAndFlush(event);

        if (confirmed != null) {
            confirmed.setPaymobTransactionId(providerReference);
            payments.save(confirmed);
        }
    }

    /**
     * The Token-purchase counterpart (phase_bu): record the event and, when it
     * was accepted, credit the purchase — in one transaction, so a replay that
     * collides on the event id credits nothing, and a credit that fails leaves
     * no event claiming it was handled.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordTokenPurchase(ProviderEvent event, Long paidPurchaseId) {
        events.saveAndFlush(event);
        if (paidPurchaseId != null) tokenPurchases.markPaid(paidPurchaseId);
    }
}
