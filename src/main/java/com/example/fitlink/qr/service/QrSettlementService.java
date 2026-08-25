package com.example.fitlink.qr.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.membership.service.ClientMembershipService;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.CashPaymentService;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrSettlementMode;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.schedule.model.ClassRegistration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * What a verified scan actually does to the ledger.
 *
 * <p>This is the only place money moves as a result of a QR, and it runs inside
 * the same transaction that consumes the credential — so a failure here rolls
 * the consumption back with it and the client is not left holding a spent code
 * for a settlement that never happened. Fail closed, in both directions.
 *
 * <p>Two shapes of work, decided by {@link QrSettlementMode}:
 * <ul>
 *   <li><b>Release</b> — card and credit. The client was charged at booking and
 *       the money has been sitting in the platform's account since. Scanning
 *       hands it to whoever earned it, on the split the payment row has carried
 *       all along.</li>
 *   <li><b>Confirm cash</b> — nothing has been collected and no payment exists.
 *       The scan is the provider saying the notes are in their hand, which is
 *       what records the payment and credits them. No escrow: you cannot hold
 *       money that is already in somebody's pocket.</li>
 * </ul>
 *
 * <p>Loyalty points ride on the same event. Buying something no longer earns
 * anything by itself — showing up does.
 */
@Service
@RequiredArgsConstructor
public class QrSettlementService {

    private final QrCredentialService credentialService;
    private final QrCredentialRepository credentialRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final CashPaymentService cashPaymentService;
    private final ClientPackageService clientPackageService;
    private final ClientMembershipService clientMembershipService;
    private final ClientMembershipRepository clientMembershipRepository;
    private final EarningsCreditService earningsCreditService;
    private final LoyaltyPointsService loyaltyPointsService;

    /**
     * The outcome of a scan, in terms a person can be shown.
     *
     * <p>Carries the subject's name rather than leaving the caller to read it
     * off the credential afterwards. The credential's associations are lazy and
     * the caller builds its response outside any transaction, so reaching back
     * into the entity there throws — the fix is for everything the response
     * needs to be resolved here, while the session is still open.
     *
     * @param headline    what happened, for the success screen
     * @param settled     money that moved as a result — zero when this scan
     *                    settled nothing (a prepaid session, a repeat entry)
     * @param pointsNote  what the client earned, or null
     * @param subjectName who the credential belongs to, for the scanner's screen
     */
    public record SettlementResult(String headline, BigDecimal settled, String pointsNote,
                                   String subjectName) {}

    /**
     * Spends the credential and settles it, in one transaction.
     *
     * <p>This lives here rather than in the orchestrator for a mundane but
     * load-bearing reason: Spring's {@code @Transactional} is applied by a
     * proxy, so a method calling its own annotated method never crosses the
     * proxy and runs with no transaction at all. Putting both halves behind one
     * public entry point on a different bean is what makes "consume and settle
     * commit together, or neither does" actually true rather than merely
     * intended.
     *
     * <p>Takes an id, not the entity the verification step already loaded, for
     * two reasons. That entity is detached — verification runs in its own
     * read-only transaction, which has closed — so every lazy association on it
     * is a dead proxy, and settlement touches nothing but lazy associations.
     * And re-reading closes the gap between "was valid a moment ago" and "is
     * being spent now": the state is checked again here, inside the transaction
     * that consumes it, so a credential revoked or spent in between is caught
     * rather than settled on stale facts.
     *
     * @throws LostRaceException when it was consumed, revoked or expired between
     *         verification and now — all of which mean the same thing to the
     *         scanner, and none of which should pay out
     */
    @Transactional
    public SettlementResult consumeAndSettle(Long credentialId, User scanner) {
        QrCredential credential = credentialRepository.findById(credentialId)
                .orElseThrow(LostRaceException::new);
        if (credential.getStatus() != QrStatus.ACTIVE || credential.isExpired()) {
            throw new LostRaceException();
        }
        if (!credentialService.consume(credential, scanner)) {
            throw new LostRaceException();
        }
        SettlementResult result = settle(credential);
        // Resolved while the session is still open — the caller has none.
        return new SettlementResult(result.headline(), result.settled(), result.pointsNote(),
                credential.getSubject().getFullName());
    }

    /** Signals that a simultaneous scan of the same code won the optimistic-lock
     *  race. Its own type so it can be told apart from a genuine settlement
     *  failure — the two mean different things and get different messages. */
    public static class LostRaceException extends RuntimeException {
        public LostRaceException() { super(null, null, false, false); }
    }

    @Transactional
    public SettlementResult settle(QrCredential credential) {
        return switch (credential.getPurpose()) {
            case SESSION    -> settleSession(credential);
            case CLASS      -> settleClass(credential);
            case PACKAGE    -> settlePackage(credential);
            case MEMBERSHIP -> settleMembershipEntry(credential);
        };
    }

    // ── sessions ─────────────────────────────────────────────────────────────

    private SettlementResult settleSession(QrCredential credential) {
        Booking booking = credential.getBooking();
        BigDecimal settled = BigDecimal.ZERO;

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH) {
            // Guarded rather than assumed: the same booking can also be
            // confirmed by hand from the coach's pending-cash list, or swept up
            // by the auto-confirm job. Whichever got there first wins, and this
            // one quietly settles nothing rather than throwing.
            if (booking.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
                cashPaymentService.confirmSession(booking.getId());
                settled = booking.getPrice() == null ? BigDecimal.ZERO : booking.getPrice();
            }
        } else {
            // A package- or membership-funded session has no payment of its own
            // — the money was taken and settled when the package was bought.
            // Scanning it still marks attendance and still earns points.
            Payment payment = paymentRepository.findByBookingId(booking.getId()).orElse(null);
            settled = paymentService.releaseHeldPayment(payment, booking.getCoach(), null);
        }

        loyaltyPointsService.awardForCompletedBooking(booking.getClient().getId());
        return new SettlementResult("Session confirmed", settled, "+5 points", null);
    }

    // ── classes ──────────────────────────────────────────────────────────────

    private SettlementResult settleClass(QrCredential credential) {
        ClassRegistration registration = credential.getClassRegistration();
        BigDecimal settled = BigDecimal.ZERO;

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH) {
            if (registration.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
                cashPaymentService.confirmClass(registration.getId());
                settled = com.example.fitlink.schedule.service.ClassRegistrationServiceImpl
                        .amountDue(registration);
            }
        } else {
            Payment payment = paymentRepository
                    .findByClassRegistrationId(registration.getId()).orElse(null);
            // Gym-led: the parties come off the schedule, not off the coach's
            // affiliation — a class belongs to the gym running it.
            settled = paymentService.releaseHeldPayment(payment,
                    registration.getClassSchedule().getCoachProfile(),
                    registration.getClassSchedule().getGym());
        }

        loyaltyPointsService.awardForAttendedClass(registration.getClient().getId());
        return new SettlementResult("Class attendance confirmed", settled, "+5 points", null);
    }

    // ── packages ─────────────────────────────────────────────────────────────

    private SettlementResult settlePackage(QrCredential credential) {
        ClientPackage clientPackage = credential.getClientPackage();
        BigDecimal settled = BigDecimal.ZERO;

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH) {
            if (clientPackage.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
                clientPackageService.confirmPayment(clientPackage.getId());
                settled = clientPackage.getPricePaid();
            }
        } else {
            Payment payment = paymentRepository
                    .findByClientPackageId(clientPackage.getId()).orElse(null);
            settled = paymentService.releaseHeldPayment(payment, clientPackage.getCoach(), null);
        }

        loyaltyPointsService.awardForPackagePurchase(clientPackage.getClient().getId());
        return new SettlementResult("Package activated", settled, "+10 points", null);
    }

    // ── membership entry ─────────────────────────────────────────────────────

    /**
     * One walk through the door.
     *
     * <p>Unlike the other three this can happen many times for one purchase —
     * which is exactly why the credential behind it is short-lived and minted
     * fresh for each entry rather than being one pass reused for a month. The
     * repetition lives in the issuing, not in the credential.
     *
     * <p>The first entry is also the one that settles the fee: a membership is
     * a promise until somebody actually uses it, and the gym's money is released
     * at the moment it stops being one. Later entries only earn points.
     */
    private SettlementResult settleMembershipEntry(QrCredential credential) {
        ClientMembership membership = credential.getClientMembership();
        BigDecimal settled = BigDecimal.ZERO;
        boolean firstUse = false;

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH
                && membership.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
            clientMembershipService.confirmPayment(membership.getId());
            settled = membership.getPricePaid();
            firstUse = true;
        } else if (membership.getSettlementStatus() == SettlementStatus.HELD) {
            // No payments row for a membership — the gym keeps the whole fee, so
            // there is no split — which is why this moves the money by hand
            // instead of going through releaseHeldPayment.
            BigDecimal fee = membership.getPricePaid();
            membership.setSettlementStatus(SettlementStatus.RELEASED);
            membership.setReleasedAt(LocalDateTime.now());
            clientMembershipRepository.save(membership);

            earningsCreditService.debitPlatform(fee, "a QR-confirmed membership");
            earningsCreditService.creditGym(membership.getGym(), fee, "a membership was used");
            settled = fee == null ? BigDecimal.ZERO : fee;
            firstUse = true;
        }

        if (firstUse) {
            loyaltyPointsService.awardForMembershipPurchase(membership.getClient().getId());
        }
        loyaltyPointsService.awardForGymEntry(membership.getClient().getId());

        return new SettlementResult("Entry allowed", settled,
                firstUse ? "+35 points" : "+10 points", null);
    }
}
