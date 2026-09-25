package com.example.fitlink.token.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.notification.TokenNotifier;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.token.model.TokenTransaction.ReferenceType;
import com.example.fitlink.user.model.ClientProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Where a refund to a client lands (phase_bu): back in Tokens when the thing
 * was bought with Tokens, into EGP My Credit otherwise — never mixed.
 *
 * <p>Every refund path first reverses the EGP out of the payment's split (or,
 * for a membership, out of what admin still holds), exactly as before, and then
 * hands the figure it got back to one of these methods instead of crediting My
 * Credit itself. Which way it goes is read off the Token ledger — a PAYMENT row
 * for this booking, class place, package or membership — not off any payment
 * method column, so it cannot disagree with how the client actually paid.
 *
 * <p>Idempotency stays where it was: the reversal before this returns zero on
 * a repeat, and so does this. The Token side is cumulative on top of that
 * (TokenWalletService.refund), so it never returns more than was spent.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ClientRefunds {

    private final TokenWalletService wallet;
    private final EarningsCreditService earningsCreditService;
    private final CreditNotifier creditNotifier;
    private final TokenNotifier tokenNotifier;

    /** What came back, and in which currency. */
    public record Refunded(BigDecimal egp, int tokens, boolean inTokens) {
        static final Refunded NOTHING = new Refunded(BigDecimal.ZERO, 0, false);

        public boolean any() {
            return inTokens ? tokens > 0 : egp.signum() > 0;
        }

        /** "3 Tokens" or "EGP 250.00", for notification text. */
        public String describe() {
            return inTokens ? tokens + (tokens == 1 ? " Token" : " Tokens") : "EGP " + egp;
        }

        /** Where it went, for notification text. */
        public String destination() {
            return inTokens ? "your Token wallet" : "your My Credit";
        }
    }

    /**
     * @param reason completes "... was added ... after &lt;reason&gt;" in the
     *               client's notification; null sends none (the caller tells
     *               the client itself)
     */
    public Refunded booking(Booking booking, BigDecimal egp, String reason) {
        return route(ReferenceType.BOOKING, booking.getId(), booking.getClient(), egp, reason);
    }

    public Refunded classPlace(ClassRegistration registration, BigDecimal egp, String reason) {
        return route(ReferenceType.CLASS_REGISTRATION, registration.getId(), registration.getClient(), egp, reason);
    }

    public Refunded clientPackage(ClientPackage clientPackage, BigDecimal egp, String reason) {
        return route(ReferenceType.CLIENT_PACKAGE, clientPackage.getId(), clientPackage.getClient(), egp, reason);
    }

    public Refunded membership(ClientMembership membership, BigDecimal egp, String reason) {
        return route(ReferenceType.CLIENT_MEMBERSHIP, membership.getId(), membership.getClient(), egp, reason);
    }

    /** A refund against a payment row, whatever it paid for. */
    public Refunded payment(Payment payment, BigDecimal egp, String reason) {
        if (payment.getBooking() != null) return booking(payment.getBooking(), egp, reason);
        if (payment.getClassRegistration() != null) return classPlace(payment.getClassRegistration(), egp, reason);
        if (payment.getClientPackage() != null) return clientPackage(payment.getClientPackage(), egp, reason);
        return route(null, null, payment.getClient(), egp, reason);
    }

    private Refunded route(ReferenceType type, Long id, ClientProfile client, BigDecimal egp, String reason) {
        if (egp == null || egp.signum() <= 0 || client == null) return Refunded.NOTHING;
        if (type != null && wallet.paidWithTokens(type, id)) {
            int tokens = wallet.refund(type, id, egp, reason == null ? "Refund" : "Refund: " + reason);
            if (reason != null) tokenNotifier.added(client.getUser().getId(), tokens, reason);
            return new Refunded(egp, tokens, true);
        }
        // §0.2a 2 — moved in the database, not read-modify-write.
        earningsCreditService.moveClient(client, egp);
        if (reason != null) creditNotifier.credited(client.getUser().getId(), egp, reason);
        return new Refunded(egp, 0, false);
    }
}
