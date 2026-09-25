package com.example.fitlink.qr.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.service.ClientMembershipService;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.CashPaymentService;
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
 *   <li><b>Held</b> — card and credit. The client was charged at booking and
 *       the money sits in admin credit. The scan no longer moves it (owner
 *       decision 2026-09-16): it is the evidence that the booked entity was
 *       there, and admin then sends the money from the payout queue
 *       (QrPayoutService), on the split the payment row carries.</li>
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
    private final CashPaymentService cashPaymentService;
    private final ClientPackageService clientPackageService;
    private final ClientMembershipService clientMembershipService;
    private final LoyaltyPointsService loyaltyPointsService;
    private final com.example.fitlink.pkg.service.PackageVisitService packageVisitService;
    private final com.example.fitlink.booking.repository.BookingRepository bookingRepository;
    private final com.example.fitlink.schedule.repository.ClassRegistrationRepository classRegistrationRepository;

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
        if (credential.getStatus() != QrStatus.ACTIVE || credential.isExpired()
                || QrCredentialService.subjectCancelled(credential)
                || QrCredentialService.deviceBindingBroken(credential)) {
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
        // Locked and re-read: an admin marking this booking CANCELLED or NO_SHOW
        // at the same moment holds the same row lock, so whichever is second
        // sees the first's status instead of writing a stale one back over it.
        Booking booking = bookingRepository.findByIdForUpdate(credential.getBooking().getId())
                .orElseThrow(LostRaceException::new);
        if (booking.getStatus() == com.example.fitlink.booking.model.BookingStatus.CANCELLED
                || booking.getStatus() == com.example.fitlink.booking.model.BookingStatus.NO_SHOW) {
            throw new LostRaceException();
        }
        BigDecimal settled = BigDecimal.ZERO;

        // The scan is the attendance event: UPCOMING or ACTIVE becomes ATTENDED
        // (BookingLifecycleStatus). It never completes the session — only the
        // coach does that. The credential is single-use and consumed in this
        // transaction, so a second scan never gets here to move it again.
        if (booking.getAttendedAt() == null) {
            booking.setAttendedAt(credential.getUsedAt() != null
                    ? credential.getUsedAt() : java.time.LocalDateTime.now());
        }

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH) {
            // Guarded rather than assumed: the same booking can also be
            // confirmed by hand from the coach's pending-cash list, or swept up
            // by the auto-confirm job. Whichever got there first wins, and this
            // one quietly settles nothing rather than throwing.
            if (booking.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
                cashPaymentService.confirmSession(booking.getId());
                settled = booking.getPrice() == null ? BigDecimal.ZERO : booking.getPrice();
            }
        }
        // Card or credit: the money stays in admin credit until admin sends it.

        // The scan takes no package session (phase_bs, owner brief 2026-09-25):
        // the booking keeps reserving it until the coach completes the session,
        // which takes it (ClientPackageService.takeSessionForCompletedBooking).

        int points = loyaltyPointsService.awardForCompletedBooking(booking.getClient().getId());
        return new SettlementResult("Session confirmed", settled, pointsNote(points), null);
    }

    // ── classes ──────────────────────────────────────────────────────────────

    private SettlementResult settleClass(QrCredential credential) {
        // Locked and re-read, as for a session: an admin cancelling or
        // no-showing this place at the same moment is seen, not overwritten.
        ClassRegistration registration = classRegistrationRepository
                .findByIdForUpdate(credential.getClassRegistration().getId())
                .orElseThrow(LostRaceException::new);
        if (registration.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.CANCELLED
                || registration.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.NO_SHOW) {
            throw new LostRaceException();
        }
        BigDecimal settled = BigDecimal.ZERO;

        // The scan is the attendance event — ATTENDED, never COMPLETED; the
        // class's coach does that (owner, 2026-09-24).
        if (registration.getAttendedAt() == null) {
            registration.setAttendedAt(credential.getUsedAt() != null
                    ? credential.getUsedAt() : java.time.LocalDateTime.now());
        }

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH) {
            if (registration.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
                cashPaymentService.confirmClass(registration.getId());
                settled = com.example.fitlink.schedule.service.ClassRegistrationServiceImpl
                        .amountDue(registration);
            }
        }
        // Card or credit: held for admin to send, as for sessions.

        int points = loyaltyPointsService.awardForAttendedClass(registration.getClient().getId());
        return new SettlementResult("Class attendance confirmed", settled, pointsNote(points), null);
    }

    // ── packages ─────────────────────────────────────────────────────────────

    /**
     * One walk-in visit on a package.
     *
     * <p>A package pass is scanned at every visit until the package ends, so
     * this runs many times for one purchase. The first scan confirms a pending
     * cash purchase and earns the purchase points. Every scan is attendance and
     * earns the visit points — and takes <b>no</b> session (phase_bs, owner
     * brief 2026-09-25): it records a {@link com.example.fitlink.pkg.model.PackageVisit},
     * which on a session-count package waits for the coach to complete it and
     * only then takes the session. On a time-based package the visit is the
     * attendance record and nothing waits. Card money is never touched here: a
     * package's payout is admin's to send from the moment it is paid.
     */
    private SettlementResult settlePackage(QrCredential credential) {
        ClientPackage clientPackage = credential.getClientPackage();
        BigDecimal settled = BigDecimal.ZERO;
        boolean firstUse = false;

        // Re-checked inside the consuming transaction: a booking made since the
        // pass was drawn may have reserved the last session.
        clientPackageService.requireScannable(clientPackage.getId());

        if (credential.getSettlementMode() == QrSettlementMode.CONFIRM_CASH
                && clientPackage.getPaymentConfirmationStatus() == PaymentConfirmationStatus.PENDING) {
            clientPackageService.confirmPayment(clientPackage.getId());
            settled = clientPackage.getPricePaid();
            firstUse = true;
        } else {
            // Card or credit: the first scan earns the purchase points. Told by
            // the scans, not by the payment — admin may have sent the money
            // before anyone walked in (2026-09-25). This code is already USED,
            // so a count of one means no visit came before it.
            firstUse = paymentRepository.findByClientPackageId(clientPackage.getId()).isPresent()
                    && credentialRepository.countUsedByClientPackageId(clientPackage.getId()) <= 1;
        }

        int points = 0;
        if (firstUse) {
            points += loyaltyPointsService.awardForPackagePurchase(clientPackage.getClient().getId());
        }
        points += loyaltyPointsService.awardForCompletedBooking(clientPackage.getClient().getId());

        // The attendance record. One per code (package_visits.qr_credential_id
        // is unique), so a replayed scan cannot add a second.
        packageVisitService.recordScan(clientPackage, credential.getId(), credential.getUsedBy(), points);

        return new SettlementResult(
                clientPackage.getSessionsRemaining() != null
                        ? "Visit recorded — the coach completes it to use a session"
                        : "Package visit confirmed",
                settled == null ? BigDecimal.ZERO : settled,
                pointsNote(points), null);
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
        } else if (membership.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            // The first entry is told by the scans: the fee may already have
            // been sent to the gym (payable on payment, 2026-09-25). The entry
            // is loyalty and check-in only — it completes no booking and takes
            // no package session.
            firstUse = credentialRepository.countUsedByClientMembershipId(membership.getId()) <= 1;
        }

        int points = 0;
        if (firstUse) {
            points += loyaltyPointsService.awardForMembershipPurchase(membership.getClient().getId());
        }
        points += loyaltyPointsService.awardForGymEntry(membership.getClient().getId());

        return new SettlementResult("Entry allowed", settled, pointsNote(points), null);
    }

    private static String pointsNote(int points) {
        return points > 0 ? "+" + points + " points" : null;
    }
}
