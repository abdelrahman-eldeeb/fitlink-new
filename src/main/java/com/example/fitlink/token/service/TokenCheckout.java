package com.example.fitlink.token.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.notification.TokenNotifier;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.service.ClassRegistrationServiceImpl;
import com.example.fitlink.token.model.TokenTransaction.ReferenceType;
import com.example.fitlink.token.service.TokenWalletService.Spent;
import com.example.fitlink.user.model.ClientProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Paying for something with Tokens (phase_bu) — the one step that differs from
 * paying by card.
 *
 * <p>Payment method is how the client pays, never what they get: each purchase
 * path builds its booking, class place, package or membership exactly as it
 * does for a card — same entitlement, same held split, same QR — and then, for
 * Tokens, calls one of these to take the Tokens for the price it settled on
 * (after any promo code). Called last, inside the purchase's own transaction:
 * when the Tokens are short, {@link com.example.fitlink.common.exception.InsufficientTokensException}
 * rolls the whole purchase back, so it is never "Tokens taken, nothing bought"
 * or "bought, no Tokens taken".
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class TokenCheckout {

    private final TokenWalletService wallet;
    private final PaymentRepository payments;
    private final TokenNotifier tokenNotifier;

    public Spent booking(Booking booking) {
        return spend(booking.getClient(), booking.getPrice(), ReferenceType.BOOKING, booking.getId(),
                payments.findByBookingId(booking.getId()).map(Payment::getId).orElse(null), null,
                "a session with " + booking.getCoach().getUser().getFullName());
    }

    public Spent classPlace(ClassRegistration registration) {
        return spend(registration.getClient(), ClassRegistrationServiceImpl.amountDue(registration),
                ReferenceType.CLASS_REGISTRATION, registration.getId(),
                payments.findByClassRegistrationId(registration.getId()).map(Payment::getId).orElse(null), null,
                "\"" + registration.getClassSchedule().getClassName() + "\"");
    }

    public Spent clientPackage(ClientPackage clientPackage) {
        return spend(clientPackage.getClient(), clientPackage.getPricePaid(), ReferenceType.CLIENT_PACKAGE,
                clientPackage.getId(),
                payments.findByClientPackageId(clientPackage.getId()).map(Payment::getId).orElse(null), null,
                "the package \"" + clientPackage.getCoachPackage().getName() + "\"");
    }

    public Spent membership(ClientMembership membership) {
        return spend(membership.getClient(), membership.getPricePaid(), ReferenceType.CLIENT_MEMBERSHIP,
                membership.getId(), null, membership.getId(),
                "the membership \"" + membership.getMembershipTier().getName() + "\"");
    }

    private Spent spend(ClientProfile client, BigDecimal price, ReferenceType type, Long id,
                        Long paymentId, Long membershipId, String what) {
        Spent spent = wallet.spend(client.getId(), price, type, id, paymentId, membershipId, what);
        tokenNotifier.used(client.getUser().getId(), spent.tokens(), what);
        return spent;
    }
}
