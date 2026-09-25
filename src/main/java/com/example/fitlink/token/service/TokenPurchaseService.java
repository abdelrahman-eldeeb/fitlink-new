package com.example.fitlink.token.service;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.exception.ServiceUnavailableException;
import com.example.fitlink.common.notification.TokenNotifier;
import com.example.fitlink.payment.service.FinancialLedgerService;
import com.example.fitlink.provider.payment.PaymentProvider;
import com.example.fitlink.token.model.TokenPackage;
import com.example.fitlink.token.model.TokenPurchase;
import com.example.fitlink.token.repository.TokenPurchaseRepository;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Buying Tokens by card (phase_bu).
 *
 * <p>Unlike every other card flow in this app — which still records the
 * payment the moment "Pay" is pressed, because no gateway is wired — this one
 * is gateway-first: a purchase is PENDING until the server has the provider's
 * own word that the charge happened, and only then are Tokens credited. The
 * provider's word is one of:
 * <ul>
 *   <li>a signed webhook (PaymentWebhookService → {@link #markPaid}), or</li>
 *   <li>{@link #confirm}: the client's app, back from the card form, asks the
 *       server to check — and the server asks the provider directly
 *       ({@code verifyPayment}). Nothing the browser says counts.</li>
 * </ul>
 * Both end in {@link #markPaid}, whose PENDING → PAID claim credits exactly
 * once however many of them arrive, backed by {@code uq_tt_purchase_once} and
 * {@code uq_ft_token_purchase_once}.
 *
 * <p>Until Paymob is connected the provider is the mock, which approves every
 * charge it issued — the same simulation as the rest of the app's card
 * payments, now behind the check a real gateway will use.
 */
@Service
@RequiredArgsConstructor
public class TokenPurchaseService {

    private static final Logger log = LoggerFactory.getLogger(TokenPurchaseService.class);

    private final TokenPurchaseRepository purchases;
    private final TokenSettingsService settings;
    private final TokenWalletService wallet;
    private final PaymentProvider provider;
    private final FinancialLedgerService ledger;
    private final TokenNotifier tokenNotifier;
    private final ClientProfileRepository clientProfiles;
    private final AuditLog auditLog;

    @Value("${fitlink.payments.currency:EGP}")
    private String currency;

    /**
     * Whether a gateway that takes no money (the mock) may sell Tokens. On for
     * local development; forced off in production (application-prod.properties,
     * and ProductionSafetyCheck refuses to boot with it on), where buying Tokens
     * waits for a real gateway — otherwise free Tokens would buy real bookings
     * whose held money admin then pays out (security review 2026-09-25).
     */
    @Value("${fitlink.payments.allow-simulated:false}")
    private boolean allowSimulated;

    /** Where the gateway sends the browser back to. Empty keeps it relative to
     *  the app; a real gateway needs the public origin here. */
    @Value("${fitlink.payments.return-base-url:}")
    private String returnBaseUrl;

    public record Checkout(TokenPurchase purchase, String redirectUrl) {}

    /**
     * Starts a card checkout for a package: the Tokens, price and Token value
     * are the server's, copied from the package and settings now.
     */
    @Transactional
    public Checkout start(Long clientId, Long tokenPackageId) {
        requireRealGateway();
        clientProfiles.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientId));
        TokenPackage pkg = settings.requireActivePackage(tokenPackageId);
        TokenPurchase purchase = purchases.saveAndFlush(TokenPurchase.builder()
                .clientProfileId(clientId)
                .tokenPackageId(pkg.getId())
                .tokens(pkg.getTokens())
                .priceEgp(pkg.getPriceEgp())
                .unitValueEgp(settings.currentValue())
                .currency(currency)
                .status(TokenPurchase.Status.PENDING)
                .provider(provider.name())
                .createdAt(LocalDateTime.now())
                .build());

        String returnUrl = returnBaseUrl + "/client/tokens?purchase=" + purchase.getId();
        PaymentProvider.CheckoutSession session;
        try {
            session = provider.createPayment(purchase.getPriceEgp(), currency,
                    reference(purchase.getId()), returnUrl);
        } catch (RuntimeException e) {
            log.warn("Could not start a card checkout for Token purchase {}", purchase.getId(), e);
            throw new ServiceUnavailableException("Card payments are unavailable right now. Please try again.");
        }
        purchase.setProviderReference(session.providerReference());
        purchases.save(purchase);
        auditLog.record("tokens.purchase.started", "purchaseId", purchase.getId(), "clientId", clientId,
                "tokens", purchase.getTokens(), "priceEgp", purchase.getPriceEgp());
        return new Checkout(purchase, session.redirectUrl());
    }

    /**
     * The client is back from the card form. Asks the provider, server to
     * server, whether the charge went through, and credits the Tokens if it
     * did. Idempotent: a purchase already PAID answers as it is.
     */
    @Transactional
    public TokenPurchase confirm(Long clientId, Long purchaseId) {
        TokenPurchase purchase = requireOwn(clientId, purchaseId);
        if (purchase.getStatus() != TokenPurchase.Status.PENDING) return purchase;
        requireRealGateway();
        if (purchase.getProviderReference() == null) {
            throw new ConflictException("This purchase never reached the card form. Start a new one.");
        }

        PaymentProvider.PaymentStatus status;
        try {
            status = provider.verifyPayment(purchase.getProviderReference());
        } catch (RuntimeException e) {
            log.warn("Could not verify Token purchase {} with {}", purchaseId, provider.name(), e);
            throw new ServiceUnavailableException("We couldn't check your payment with the card provider. "
                    + "Try again in a moment — you won't be charged twice.");
        }
        if (!status.paid()) {
            // Still in progress at the gateway, or declined; a later webhook or
            // confirm settles it. Nothing is credited.
            return purchase;
        }
        String mismatch = mismatch(purchase, status.amount(), status.currency());
        if (mismatch != null) {
            // Returned, not thrown: a throw would roll the FAILED mark back.
            purchases.markFailed(purchaseId, mismatch);
            auditLog.record("tokens.purchase.rejected", "purchaseId", purchaseId, "reason", mismatch);
            return purchases.findById(purchaseId).orElseThrow();
        }
        markPaid(purchaseId);
        return purchases.findById(purchaseId).orElseThrow();
    }

    /**
     * PENDING → PAID and the Tokens, once. Joins the caller's transaction — the
     * webhook's, so the event record and the credit commit together.
     *
     * @return true when this call credited the Tokens; false when it was already done
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public boolean markPaid(Long purchaseId) {
        if (purchases.claimPaid(purchaseId) != 1) return false;
        // Re-read after the claim: the entity the caller may hold says PENDING.
        TokenPurchase purchase = purchases.findById(purchaseId).orElseThrow();
        wallet.creditPurchase(purchase);
        ledger.tokenPurchase(purchase);
        auditLog.record("tokens.purchase.paid", "purchaseId", purchaseId,
                "clientId", purchase.getClientProfileId(), "tokens", purchase.getTokens());
        clientProfiles.findById(purchase.getClientProfileId()).ifPresent(c ->
                tokenNotifier.added(c.getUser().getId(), purchase.getTokens(), "your card purchase"));
        return true;
    }

    /** Which purchase a provider callback is about, by the reference the
     *  provider was handed or the one it handed back. */
    @Transactional(readOnly = true)
    public Optional<TokenPurchase> findByReference(String reference) {
        if (reference == null) return Optional.empty();
        String r = reference.trim();
        if (r.startsWith(REFERENCE_PREFIX)) {
            try {
                return purchases.findById(Long.parseLong(r.substring(REFERENCE_PREFIX.length())));
            } catch (NumberFormatException notOurs) {
                return Optional.empty();
            }
        }
        return purchases.findByProviderAndProviderReference(provider.name(), r);
    }

    /** Null when the provider's figures match what this purchase costs. */
    public String mismatch(TokenPurchase purchase, BigDecimal amount, String chargedCurrency) {
        if (chargedCurrency == null || !purchase.getCurrency().equalsIgnoreCase(chargedCurrency)) {
            return "Currency " + chargedCurrency + " does not match " + purchase.getCurrency() + ".";
        }
        if (amount == null || purchase.getPriceEgp().compareTo(amount) != 0) {
            return "Provider charged " + amount + " but this purchase is " + purchase.getPriceEgp() + ".";
        }
        return null;
    }

    @Transactional(readOnly = true)
    public TokenPurchase requireOwn(Long clientId, Long purchaseId) {
        return purchases.findById(purchaseId)
                .filter(p -> p.getClientProfileId().equals(clientId))
                .orElseThrow(() -> new ResourceNotFoundException("Token purchase not found: " + purchaseId));
    }

    private void requireRealGateway() {
        if (!provider.isConfigured() && !allowSimulated) {
            throw new ServiceUnavailableException(
                    "Buying Tokens is not available yet — card payments are not connected.");
        }
    }

    static final String REFERENCE_PREFIX = "TOK-";

    static String reference(Long purchaseId) {
        return REFERENCE_PREFIX + purchaseId;
    }
}
