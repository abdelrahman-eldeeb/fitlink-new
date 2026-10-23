package com.example.fitlink.payment.service;

import com.example.fitlink.common.exception.ServiceUnavailableException;
import com.example.fitlink.provider.payment.PaymentProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Refuses a card sale that no gateway would actually charge.
 *
 * <p>Sessions, classes, packages, memberships and penalty settlements paid "by
 * card" are recorded as paid without any provider being asked — the only
 * provider is the mock (PRODUCTION_READINESS_REPORT B2 / FL-02). In production
 * that is a free product and "held" escrow that does not exist. Token
 * purchases were already closed this way (TokenPurchaseService); this is the
 * same rule for every other card path (security audit 2026-10-22, SA-09).
 *
 * <p>Development is unchanged: {@code fitlink.payments.allow-simulated} is true
 * in application.properties, and ProductionSafetyCheck refuses to boot prod
 * with it on. When a real gateway is wired in, {@code isConfigured()} turns
 * true and this lets card sales through — at which point each path must call
 * that gateway before recording the money, which this class does not do.
 */
@Component
@RequiredArgsConstructor
public class CardPaymentGate {

    private final PaymentProvider provider;

    @Value("${fitlink.payments.allow-simulated:false}")
    private boolean allowSimulated;

    public void requireAvailable() {
        if (!provider.isConfigured() && !allowSimulated) {
            throw new ServiceUnavailableException(
                    "Card payments are not available yet. Pay with FitLink Tokens or try again later.");
        }
    }
}
