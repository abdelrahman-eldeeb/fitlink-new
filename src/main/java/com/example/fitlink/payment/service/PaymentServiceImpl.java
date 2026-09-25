package com.example.fitlink.payment.service;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;
import com.example.fitlink.payment.model.FinancialTransactionType;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentPurpose;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.service.ClassRegistrationServiceImpl;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.CoachProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * US-06 - charges the client the full price; no platform commission (the
 * platform earns via subscriptions, not transaction fees). The only math
 * here is splitting that full amount between coach and gym - the client
 * always pays 100%, the split only decides where that 100% lands.
 */
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    /** What a client gets back for a paid session or class cancelled late. */
    private static final BigDecimal LATE_CANCELLATION_REFUND = BigDecimal.valueOf(50);

    // Completes CreditNotifier's "... was added to your My Credit balance
    // after <reason>" / "... was taken ... for <reason>".
    private static final String REASON_SESSION = "a session was paid for";
    private static final String REASON_SESSION_REFUND = "a refunded session";
    private static final String REASON_PACKAGE = "a package was bought";
    private static final String REASON_CLASS = "a class place was paid for";
    private static final String REASON_CLASS_REFUND = "a refunded class place";
    private static final String REASON_PACKAGE_REFUND = "a refunded package";
    private static final String REASON_HOLD = "a payment awaiting its QR scan";
    private static final String REASON_RELEASE = "a QR-confirmed payment";

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final PromoRedemptionService promoRedemptionService;
    private final EarningsCreditService earningsCreditService;
    private final com.example.fitlink.user.repository.CoachProfileRepository coachProfileRepository;
    private final AuditLog auditLog;
    private final FinancialLedgerService ledger;
    private final com.example.fitlink.token.service.ClientRefunds clientRefunds;

    @Override
    @Transactional
    public void recordSessionPayment(Booking booking) {
        recordSessionPayment(booking, SettlementStatus.RELEASED);
    }

    @Override
    @Transactional
    public void recordSessionPayment(Booking booking, SettlementStatus settlement) {
        // Prepaid bookings carry a zero price: the money was taken when the
        // package or membership was bought and is already counted there.
        BigDecimal amount = booking.getPrice();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return;
        if (booking.getClientPackage() != null || booking.getClientMembership() != null) return;
        // Idempotent by design: a cash booking can reach confirmation from the
        // gym, the coach, or the auto-confirm sweep, and only one of them can
        // win the unique booking_id.
        if (paymentRepository.findByBookingId(booking.getId()).isPresent()) return;

        BigDecimal gymPayoutAmount = computeGymPayout(booking.getCoach(), amount);
        Payment payment = paymentRepository.save(Payment.builder()
                .booking(booking)
                .client(booking.getClient())
                .amount(amount)
                .gymPayoutAmount(gymPayoutAmount)
                .coachPayoutAmount(gymPayoutAmount == null ? amount : amount.subtract(gymPayoutAmount))
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .settlementStatus(settlement)
                .releasedAt(settlement == SettlementStatus.RELEASED ? LocalDateTime.now() : null)
                .build());

        ledger.clientPayment(payment, booking.getPaymentMethod() == null ? null : booking.getPaymentMethod().name());
        settleOrHold(payment, booking.getCoach(), null, REASON_SESSION);
    }

    @Override
    @Transactional
    public void refundSessionPayment(Booking booking) {
        refundPortionOfSessionPayment(booking, ONE_HUNDRED);
    }

    @Override
    @Transactional
    public BigDecimal refundPortionOfSessionPayment(Booking booking, BigDecimal percentage) {
        return paymentRepository.findByBookingIdForUpdate(booking.getId())
                .filter(p -> p.getStatus() == PaymentStatus.COMPLETED)
                // The client has their money back, so it stops being the
                // coach's and the gym's — the same split, taken back out.
                .map(p -> reverseCoachLedSplit(p, booking.getCoach(), percentage, REASON_SESSION_REFUND))
                .orElse(BigDecimal.ZERO);
    }

    @Override
    @Transactional
    public void recordPackagePayment(ClientPackage clientPackage) {
        recordPackagePayment(clientPackage, SettlementStatus.RELEASED);
    }

    @Override
    @Transactional
    public void recordPackagePayment(ClientPackage clientPackage, SettlementStatus settlement) {
        BigDecimal amount = clientPackage.getPricePaid();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return;
        // A cash package reaches confirmation from the coach, the gym, or the
        // stale-purchase sweeper; only one of them can win the unique
        // client_package_id, so check before writing rather than after.
        if (paymentRepository.findByClientPackageId(clientPackage.getId()).isPresent()) return;

        BigDecimal gymPayoutAmount = computeGymPayout(clientPackage.getCoach(), amount);
        Payment payment = paymentRepository.save(Payment.builder()
                .clientPackage(clientPackage)
                .client(clientPackage.getClient())
                .amount(amount)
                .gymPayoutAmount(gymPayoutAmount)
                .coachPayoutAmount(gymPayoutAmount == null ? amount : amount.subtract(gymPayoutAmount))
                .purpose(PaymentPurpose.PACKAGE)
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .settlementStatus(settlement)
                .releasedAt(settlement == SettlementStatus.RELEASED ? LocalDateTime.now() : null)
                .build());

        // Whole price up front, split once — an independent coach's balance
        // takes all of it, an affiliated one's takes their share while the
        // gym's takes the cut. Unless it is held, in which case none of them
        // see it until the QR is scanned.
        ledger.clientPayment(payment,
                clientPackage.getPaymentMethod() == null ? null : clientPackage.getPaymentMethod().name());
        settleOrHold(payment, clientPackage.getCoach(), null, REASON_PACKAGE);
    }

    @Override
    @Transactional
    public void recordClassPayment(ClassRegistration registration) {
        recordClassPayment(registration, SettlementStatus.RELEASED);
    }

    @Override
    @Transactional
    public void recordClassPayment(ClassRegistration registration, SettlementStatus settlement) {
        // A membership-covered place brought in no money of its own — it was
        // paid for when the membership was bought, and counting it again would
        // pay the gym twice for the same client.
        if (registration.getClientMembership() != null) return;
        BigDecimal amount = ClassRegistrationServiceImpl.amountDue(registration);
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return;
        // A cash place is confirmed by the gym or by the auto-confirm sweep,
        // and only one of them can win the unique class_registration_id.
        if (paymentRepository.findByClassRegistrationId(registration.getId()).isPresent()) return;

        BigDecimal coachPayoutAmount = computeCoachShareOfClass(
                registration.getClassSchedule().getCoachProfile(), amount);
        Payment payment = paymentRepository.save(Payment.builder()
                .classRegistration(registration)
                .client(registration.getClient())
                .amount(amount)
                // The gym keeps everything the coach isn't owed — the mirror of
                // how a booking leaves the coach whatever the gym didn't take.
                .gymPayoutAmount(amount.subtract(coachPayoutAmount))
                .coachPayoutAmount(coachPayoutAmount)
                .purpose(PaymentPurpose.CLASS)
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .settlementStatus(settlement)
                .releasedAt(settlement == SettlementStatus.RELEASED ? LocalDateTime.now() : null)
                .build());

        // Both halves land, and the gym is the schedule's own gym rather than
        // the coach's affiliation — a class is the gym's even when the coach
        // staffed onto it belongs somewhere else.
        ledger.clientPayment(payment,
                registration.getPaymentMethod() == null ? null : registration.getPaymentMethod().name());
        settleOrHold(payment, registration.getClassSchedule().getCoachProfile(),
                registration.getClassSchedule().getGym(), REASON_CLASS);
    }

    @Override
    @Transactional
    public void refundClassPayment(Long registrationId) {
        refundPortionOfClassPayment(registrationId, ONE_HUNDRED);
    }

    @Override
    @Transactional
    public BigDecimal refundPortionOfClassPayment(Long registrationId, BigDecimal percentage) {
        return paymentRepository.findByClassRegistrationIdForUpdate(registrationId)
                .filter(p -> p.getStatus() == PaymentStatus.COMPLETED)
                .map(p -> {
                    // Gym-led, so the parties come off the schedule rather than
                    // the coach's affiliation — the same asymmetry the credit
                    // side has.
                    ClassSchedule schedule = p.getClassRegistration().getClassSchedule();
                    return reverseSplit(p, coachToRefund(schedule), schedule.getGym(),
                            percentage, REASON_CLASS_REFUND);
                })
                .orElse(BigDecimal.ZERO);
    }

    @Override
    @Transactional
    public BigDecimal refundClientCancellation(Booking booking) {
        BigDecimal refund = refundPortionOfSessionPayment(booking,
                clientCancellationRefundPercentage(booking.getScheduledStart()));
        // Back the way it was paid: Tokens for a Token booking, My Credit for card.
        if (refund.signum() > 0) clientRefunds.booking(booking, refund, "you cancelled your session");
        return refund;
    }

    @Override
    @Transactional
    public BigDecimal refundClientClassCancellation(ClassRegistration registration) {
        ClassSchedule schedule = registration.getClassSchedule();
        BigDecimal refund = refundPortionOfClassPayment(registration.getId(),
                clientCancellationRefundPercentage(
                        LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime())));
        if (refund.signum() > 0) clientRefunds.classPlace(registration, refund, "you cancelled your class place");
        return refund;
    }

    @Override
    @Transactional
    public BigDecimal refundHeldLateCancellationFee(Long registrationId) {
        // Locked, so a concurrent Send (claimForRelease) and a retried cancel
        // both see what this one wrote: REFUNDED, or RELEASED if Send got there
        // first.
        return refundHeldKeptHalf(paymentRepository.findByClassRegistrationIdForUpdate(registrationId),
                "payment.lateCancellationFee.sentBeforeGymCancel", "registrationId", registrationId,
                p -> {
                    ClassSchedule schedule = p.getClassRegistration().getClassSchedule();
                    // 100% of what is left: reverseSplit caps each side at what
                    // the payment still carries, so this is the kept half exactly.
                    return reverseSplit(p, schedule.getCoachProfile(), schedule.getGym(),
                            ONE_HUNDRED, REASON_CLASS_REFUND);
                });
    }

    @Override
    @Transactional
    public BigDecimal refundHeldLateCancellationFeeForBooking(Long bookingId) {
        // The same lock as the class version, on the session's payment row.
        return refundHeldKeptHalf(paymentRepository.findByBookingIdForUpdate(bookingId),
                "payment.lateCancellationFee.sentBeforeCoachCancel", "bookingId", bookingId,
                p -> reverseCoachLedSplit(p, p.getBooking().getCoach(), ONE_HUNDRED, REASON_SESSION_REFUND));
    }

    /**
     * The shared body of both kept-half refunds. {@code locked} must come from a
     * FOR UPDATE read; everything below is decided on that locked row.
     */
    private BigDecimal refundHeldKeptHalf(java.util.Optional<Payment> locked, String sentAuditEvent,
                                          String subjectKey, Long subjectId,
                                          java.util.function.Function<Payment, BigDecimal> reverse) {
        return locked
                .filter(p -> p.getStatus() == PaymentStatus.COMPLETED)
                // A late cancel always left the split partly reversed; a whole
                // one is not a kept half and is not this method's to refund.
                .filter(p -> heldRemainder(p).compareTo(nullToZero(p.getAmount())) < 0)
                .map(p -> {
                    if (p.getSettlementStatus() != SettlementStatus.HELD) {
                        // Admin already sent the kept half. Taking it back off
                        // the provider is the owner's call, not this method's.
                        auditLog.record(sentAuditEvent, "paymentId", p.getId(), subjectKey, subjectId,
                                "keptHalf", heldRemainder(p));
                        return BigDecimal.ZERO;
                    }
                    if (p.getCoachReleasedAt() != null || p.getGymReleasedAt() != null) {
                        // One share already went on its own (its payee's
                        // partner was suspended): that share is logged like a
                        // sent half, and only the share still held comes back.
                        return reverseHeldSharesOnly(p, sentAuditEvent, subjectKey, subjectId);
                    }
                    return reverse.apply(p);
                })
                .orElse(BigDecimal.ZERO);
    }

    /**
     * A kept half with one share sent and the other still held: the held share
     * goes back to the client out of escrow, the sent one stays where it is.
     * Nothing is held afterwards, so the payment is settled (RELEASED); it
     * stays COMPLETED because the sent share is still earned.
     */
    private BigDecimal reverseHeldSharesOnly(Payment p, String sentAuditEvent, String subjectKey, Long subjectId) {
        BigDecimal coachBack = p.getCoachReleasedAt() == null ? nullToZero(p.getCoachPayoutAmount()) : BigDecimal.ZERO;
        BigDecimal gymBack = p.getGymReleasedAt() == null ? nullToZero(p.getGymPayoutAmount()) : BigDecimal.ZERO;
        BigDecimal back = coachBack.add(gymBack);
        auditLog.record(sentAuditEvent, "paymentId", p.getId(), subjectKey, subjectId,
                "keptHalf", heldRemainder(p).subtract(back));
        if (back.signum() <= 0) return BigDecimal.ZERO;
        p.setCoachPayoutAmount(nullToZero(p.getCoachPayoutAmount()).subtract(coachBack));
        if (p.getGymPayoutAmount() != null) p.setGymPayoutAmount(p.getGymPayoutAmount().subtract(gymBack));
        p.setSettlementStatus(SettlementStatus.RELEASED);
        p.setReleasedAt(LocalDateTime.now());
        paymentRepository.save(p);
        earningsCreditService.debitPlatform(back, REASON_CLASS_REFUND);
        auditLog.record("payment.refunded", "paymentId", p.getId(), "clientRefund", back,
                "reason", "held share of a kept half", "settlement", SettlementStatus.HELD);
        return back;
    }

    /** All of it back, or — inside the late window — half; the other half is
     *  the late-cancellation fee, kept for the coach and gym. */
    private static BigDecimal clientCancellationRefundPercentage(LocalDateTime start) {
        return CancellationWindow.isWithinPenaltyWindow(start) ? LATE_CANCELLATION_REFUND : ONE_HUNDRED;
    }

    @Override
    @Transactional
    public BigDecimal refundPortionOfPackagePayment(ClientPackage clientPackage, BigDecimal percentage) {
        return paymentRepository.findByClientPackageIdForUpdate(clientPackage.getId())
                .filter(p -> p.getStatus() == PaymentStatus.COMPLETED)
                .map(p -> reverseCoachLedSplit(p, clientPackage.getCoach(), percentage, REASON_PACKAGE_REFUND))
                .orElse(BigDecimal.ZERO);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal amountPaidForBooking(Long bookingId) {
        return completedAmount(paymentRepository.findByBookingId(bookingId));
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal amountPaidForClassRegistration(Long registrationId) {
        return completedAmount(paymentRepository.findByClassRegistrationId(registrationId));
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal amountPaidForPackage(Long clientPackageId) {
        return completedAmount(paymentRepository.findByClientPackageId(clientPackageId));
    }

    private BigDecimal completedAmount(java.util.Optional<Payment> payment) {
        return payment.filter(p -> p.getStatus() == PaymentStatus.COMPLETED)
                .map(Payment::getAmount)
                .orElse(BigDecimal.ZERO);
    }

    /**
     * Where a freshly recorded payment's money goes.
     *
     * <p>RELEASED puts it straight in the earners' balances, which is what
     * every payment did before QR settlement existed and what cash still does —
     * a cash payment is only recorded at the moment somebody confirms the notes
     * are in their hand, so there is nothing left to wait for.
     *
     * <p>HELD parks the whole amount in the platform's account instead. The
     * split is still computed and still on the row, so reports and the eventual
     * release both already know who is owed what; the only thing withheld is
     * the ability to spend it. What frees it is a scan of the transaction's QR
     * credential — the client and the provider jointly saying it happened.
     *
     * @param gym the gym for a gym-led (class) payment; null for a coach-led
     *            one, where the gym is read off the coach's affiliation.
     */
    private void settleOrHold(Payment payment, CoachProfile coach, Gym gym, String reason) {
        if (payment.getSettlementStatus() == SettlementStatus.HELD) {
            // The full amount, not the split: escrow owes one number, and
            // holding the parts separately would only invite them to drift.
            earningsCreditService.creditPlatform(payment.getAmount(), REASON_HOLD);
            return;
        }
        payOut(payment, coach, gym, reason);
    }

    /**
     * Moves a held payment out of the platform's account and into the balances
     * of whoever earned it, on the split the row has carried since it was
     * written.
     *
     * <p>Idempotent on {@code settlementStatus}: a credential is single-use, but
     * a retried request or a second code somehow reaching here must not pay the
     * same money out twice, and the status flip is the guard that stops it.
     *
     * @return what was actually released — zero when there was nothing held.
     */
    @Override
    @Transactional
    public BigDecimal releaseHeldPayment(Payment payment, CoachProfile coach, Gym gym) {
        return releaseHeldShares(payment, coach, gym, true, true);
    }

    @Override
    @Transactional
    public BigDecimal releaseHeldShares(Payment payment, CoachProfile coach, Gym gym,
                                        boolean coachShare, boolean gymShare) {
        if (payment == null || payment.getSettlementStatus() != SettlementStatus.HELD) {
            return BigDecimal.ZERO;
        }
        if (payment.getStatus() != PaymentStatus.COMPLETED) {
            // Refunded before it was ever released: the money went back to the
            // client, so there is nothing to hand the provider.
            return BigDecimal.ZERO;
        }
        // A share is owed while it has money in it and has not gone on its own.
        boolean coachOwed = nullToZero(payment.getCoachPayoutAmount()).signum() > 0
                && payment.getCoachReleasedAt() == null;
        boolean gymOwed = nullToZero(payment.getGymPayoutAmount()).signum() > 0
                && payment.getGymReleasedAt() == null;
        boolean sendCoach = coachShare && coachOwed;
        boolean sendGym = gymShare && gymOwed;
        boolean whole = sendCoach == coachOwed && sendGym == gymOwed
                && payment.getCoachReleasedAt() == null && payment.getGymReleasedAt() == null;
        if (!whole) {
            return releaseShares(payment, coach, gym, sendCoach, sendGym);
        }

        // The two checks above are a courtesy — they answer cheaply and give a
        // clear result for the ordinary "already released" case. They are NOT
        // the guard. Read-then-write is a race: two requests arriving together
        // both saw HELD here, both fell through, and both credited the coach. A
        // concurrency test caught exactly that, paying out 400.00 against a
        // 200.00 payment, because nothing locks this row and it carries no
        // @Version.
        //
        // The guard is the conditional UPDATE below, where the database
        // evaluates "is it still HELD?" in the same statement that changes it.
        // Exactly one caller gets a 1 back; everyone else gets 0 and leaves
        // without paying anything out.
        LocalDateTime now = LocalDateTime.now();
        if (paymentRepository.claimForRelease(payment.getId(), now) == 0) {
            return BigDecimal.ZERO;
        }
        // Keep the in-memory copy consistent with the row we just won.
        payment.setSettlementStatus(SettlementStatus.RELEASED);
        payment.setReleasedAt(now);

        // What is still held is the two payout columns, not `amount`. They are
        // equal when nothing has been refunded (the split is written to sum to
        // the amount), but a partial refund before the scan takes its share out
        // of the columns and out of escrow, and `amount` deliberately does not
        // move. Debiting `amount` here would then take out more than is left.
        BigDecimal stillHeld = heldRemainder(payment);
        earningsCreditService.debitPlatform(stillHeld, REASON_RELEASE);
        payOut(payment, coach, gym, REASON_RELEASE);
        Gym payeeGym = gym != null ? gym : coach == null ? null : coach.getAffiliatedGym();
        if (coach != null) {
            ledger.payout(payment, FinancialTransactionType.COACH_PAYOUT, payment.getCoachPayoutAmount(), coach, null);
        }
        if (payeeGym != null) {
            ledger.payout(payment, FinancialTransactionType.GYM_PAYOUT, payment.getGymPayoutAmount(), null, payeeGym);
        }
        auditLog.record("payment.escrow.released",
                "paymentId", payment.getId(), "amount", stillHeld,
                "coachProfileId", coach == null ? null : coach.getId());
        return stillHeld;
    }

    /**
     * One share, or both one at a time, when the payment is not going out
     * whole: a party is suspended, or one share already went. Each share is
     * claimed by its own conditional UPDATE — the same one-caller-wins guard
     * as the whole claim — and only a won share is paid. The claim that takes
     * the last share also flips the payment to RELEASED in the database; the
     * lines after it keep the managed copy in step.
     */
    private BigDecimal releaseShares(Payment payment, CoachProfile coach, Gym gym,
                                     boolean sendCoach, boolean sendGym) {
        LocalDateTime now = LocalDateTime.now();
        BigDecimal sent = BigDecimal.ZERO;
        if (sendCoach && paymentRepository.claimCoachShareForRelease(payment.getId(), now) == 1) {
            payment.setCoachReleasedAt(now);
            BigDecimal share = nullToZero(payment.getCoachPayoutAmount());
            earningsCreditService.debitPlatform(share, REASON_RELEASE);
            earningsCreditService.creditCoach(coach, share, REASON_RELEASE);
            if (coach != null) ledger.payout(payment, FinancialTransactionType.COACH_PAYOUT, share, coach, null);
            sent = sent.add(share);
        }
        if (sendGym && paymentRepository.claimGymShareForRelease(payment.getId(), now) == 1) {
            payment.setGymReleasedAt(now);
            BigDecimal share = nullToZero(payment.getGymPayoutAmount());
            earningsCreditService.debitPlatform(share, REASON_RELEASE);
            // Gym-led: the class's own gym. Coach-led: the coach's affiliation.
            Gym payeeGym = gym != null ? gym : coach == null ? null : coach.getAffiliatedGym();
            earningsCreditService.creditGym(payeeGym, share, REASON_RELEASE);
            if (payeeGym != null) ledger.payout(payment, FinancialTransactionType.GYM_PAYOUT, share, null, payeeGym);
            sent = sent.add(share);
        }
        if (sent.signum() <= 0) return BigDecimal.ZERO;
        if (nothingLeftHeld(payment)) {
            payment.setSettlementStatus(SettlementStatus.RELEASED);
            payment.setReleasedAt(now);
        }
        auditLog.record("payment.escrow.shareReleased",
                "paymentId", payment.getId(), "amount", sent,
                "coachShare", payment.getCoachReleasedAt() != null, "gymShare", payment.getGymReleasedAt() != null,
                "coachProfileId", coach == null ? null : coach.getId());
        return sent;
    }

    @Override
    @Transactional
    public HeldRefund refundHeldPortion(Payment payment, BigDecimal amount, CoachProfile coach, Gym gym,
                                        String reason) {
        if (payment.getStatus() != PaymentStatus.COMPLETED || payment.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("Nothing of this payment is still held by FitLink.");
        }
        BigDecimal coachHeld = payment.getCoachReleasedAt() == null ? nullToZero(payment.getCoachPayoutAmount())
                : BigDecimal.ZERO;
        BigDecimal gymHeld = payment.getGymReleasedAt() == null ? nullToZero(payment.getGymPayoutAmount())
                : BigDecimal.ZERO;
        BigDecimal held = coachHeld.add(gymHeld);
        if (amount == null || amount.signum() <= 0) {
            throw new ConflictException("Enter an amount to send to the client.");
        }
        amount = toPiastres(amount);
        if (amount.compareTo(held) > 0) {
            throw new ConflictException("FitLink holds only EGP " + held + " of this payment, so at most that "
                    + "can be sent to the client.");
        }
        // In proportion to what each share still holds; the gym takes the
        // remainder, so the two parts always add up to the amount exactly.
        BigDecimal coachPart = amount.multiply(coachHeld).divide(held, 2, RoundingMode.HALF_UP).min(coachHeld);
        BigDecimal gymPart = amount.subtract(coachPart);
        if (gymPart.compareTo(gymHeld) > 0) {
            gymPart = gymHeld;
            coachPart = amount.subtract(gymPart);
        }
        payment.setCoachPayoutAmount(nullToZero(payment.getCoachPayoutAmount()).subtract(coachPart));
        if (payment.getGymPayoutAmount() != null) {
            payment.setGymPayoutAmount(payment.getGymPayoutAmount().subtract(gymPart));
        }
        if (amount.compareTo(held) == 0) {
            if (payment.getCoachReleasedAt() == null && payment.getGymReleasedAt() == null) {
                // Everything came back: the row stops being revenue, as a full
                // refund does in reverseSplit.
                payment.setStatus(PaymentStatus.REFUNDED);
            } else {
                // The share already sent is all that is left of it.
                payment.setSettlementStatus(SettlementStatus.RELEASED);
                payment.setReleasedAt(LocalDateTime.now());
            }
        }
        paymentRepository.save(payment);
        earningsCreditService.debitPlatform(amount, reason);
        String reference = ledger.refund(payment, amount, coachPart, gymPart, coach, gym);
        auditLog.record("payment.heldRefund", "paymentId", payment.getId(), "clientRefund", amount,
                "coachShare", coachPart, "gymShare", gymPart);
        return new HeldRefund(amount, reference);
    }

    /** An amount at exactly two decimals; more precision than a piastre is refused. */
    public static BigDecimal toPiastres(BigDecimal amount) {
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Amounts are in pounds and piastres: at most two decimals.");
        }
    }

    /** Every share with money in it has gone on its own. The same test the
     *  share claims make in SQL when they flip the payment to RELEASED. */
    private boolean nothingLeftHeld(Payment payment) {
        return (nullToZero(payment.getCoachPayoutAmount()).signum() == 0 || payment.getCoachReleasedAt() != null)
                && (nullToZero(payment.getGymPayoutAmount()).signum() == 0 || payment.getGymReleasedAt() != null);
    }

    /** What escrow is still holding for a payment: the un-refunded part of the
     *  split. Equal to {@code amount} until something is refunded. */
    private BigDecimal heldRemainder(Payment payment) {
        return nullToZero(payment.getCoachPayoutAmount())
                .add(nullToZero(payment.getGymPayoutAmount()));
    }

    /** The credit half of a settlement, shared by "release now" and "release
     *  later" so the two can never disagree about who gets what. */
    private void payOut(Payment payment, CoachProfile coach, Gym gym, String reason) {
        if (gym != null) {
            // Gym-led: the coach takes their agreed share, the gym keeps the rest.
            earningsCreditService.creditCoach(coach, payment.getCoachPayoutAmount(), reason);
            earningsCreditService.creditGym(gym, payment.getGymPayoutAmount(), reason);
            return;
        }
        creditCoachLedSplit(coach, payment, reason);
    }

    /**
     * The coach-led split — sessions and packages. The coach's side is whatever
     * the payment recorded (the full amount when independent), and the gym's
     * side is its cut, which only exists when the coach is affiliated.
     */
    private void creditCoachLedSplit(CoachProfile coach, Payment payment, String reason) {
        earningsCreditService.creditCoach(coach, payment.getCoachPayoutAmount(), reason);
        earningsCreditService.creditGym(
                coach == null ? null : coach.getAffiliatedGym(), payment.getGymPayoutAmount(), reason);
    }

    /** The coach-led reversal — the gym is the coach's own affiliation. */
    private BigDecimal reverseCoachLedSplit(Payment payment, CoachProfile coach,
                                            BigDecimal percentage, String reason) {
        return reverseSplit(payment, coach, coach == null ? null : coach.getAffiliatedGym(),
                percentage, reason);
    }

    /**
     * Takes {@code percentage} of a payment back off the two parties and
     * reports what the client is therefore owed.
     *
     * The client's figure is rounded first and the coach's share is rounded
     * against it; the gym is then given **the remainder** rather than its own
     * rounding. That is what guarantees coachShare + gymShare == clientRefund
     * exactly — round the two sides independently and a 33.33% refund leaves a
     * piastre unaccounted for, which over a few thousand disputes is a real
     * hole in the ledger.
     */
    private BigDecimal reverseSplit(Payment payment, CoachProfile coach, Gym gym,
                                    BigDecimal percentage, String reason) {
        BigDecimal clientRefund = share(payment.getAmount(), percentage);
        if (clientRefund.compareTo(BigDecimal.ZERO) <= 0) return BigDecimal.ZERO;

        BigDecimal coachShare = share(payment.getCoachPayoutAmount(), percentage);
        // Never promise back more than the coach was actually paid.
        coachShare = coachShare.min(nullToZero(payment.getCoachPayoutAmount())).min(clientRefund);
        BigDecimal gymShare = clientRefund.subtract(coachShare)
                .min(nullToZero(payment.getGymPayoutAmount()));
        // If either cap bit, the client is owed exactly what was actually taken
        // back and not a piastre more — the invariant holds unconditionally.
        clientRefund = coachShare.add(gymShare);

        payment.setCoachPayoutAmount(nullToZero(payment.getCoachPayoutAmount()).subtract(coachShare));
        if (payment.getGymPayoutAmount() != null) {
            payment.setGymPayoutAmount(payment.getGymPayoutAmount().subtract(gymShare));
        }
        // A full refund leaves nothing behind, so the row stops being revenue
        // outright; a partial one keeps counting, just for less. `amount` stays
        // put either way — it records what the client was charged, which is
        // still true however much of it came back.
        if (percentage.compareTo(ONE_HUNDRED) >= 0) {
            payment.setStatus(PaymentStatus.REFUNDED);
        }
        paymentRepository.save(payment);

        // Who the money comes back off depends on whether it ever reached them.
        // A RELEASED payment is in the coach's and the gym's balances, so that
        // is where the reversal lands. A HELD one is still in the platform's
        // holding account — settleOrHold put the whole amount there and payOut
        // never ran — so debiting the parties would take back earnings they
        // were never credited, push them negative, and leave the escrow sitting
        // there funding nothing. The client's refund has to come out of the
        // escrow that is actually holding it.
        //
        // Per share (phase_ba): a HELD payment can have one share already sent
        // on its own. That share is in its party's balance, so its part of the
        // refund comes back off them; the part still held comes out of escrow.
        if (payment.getSettlementStatus() == SettlementStatus.HELD) {
            BigDecimal fromEscrow = BigDecimal.ZERO;
            if (payment.getCoachReleasedAt() != null) {
                requirePayee(coach, coachShare, "coach", payment);
                earningsCreditService.debitCoach(coach, coachShare, reason);
            } else fromEscrow = fromEscrow.add(coachShare);
            if (payment.getGymReleasedAt() != null) {
                requirePayee(gym, gymShare, "gym", payment);
                earningsCreditService.debitGym(gym, gymShare, reason);
            } else fromEscrow = fromEscrow.add(gymShare);
            earningsCreditService.debitPlatform(fromEscrow, reason);
        } else {
            requirePayee(coach, coachShare, "coach", payment);
            requirePayee(gym, gymShare, "gym", payment);
            earningsCreditService.debitCoach(coach, coachShare, reason);
            earningsCreditService.debitGym(gym, gymShare, reason);
        }
        ledger.refund(payment, clientRefund, coachShare, gymShare, coach, gym);
        auditLog.record("payment.refunded",
                "paymentId", payment.getId(), "clientRefund", clientRefund,
                "percentage", percentage, "reason", reason,
                "settlement", payment.getSettlementStatus());
        return clientRefund;
    }

    /**
     * A share that already left escrow is in somebody's balance, so a refund of
     * it has to come back off them. debitCoach/debitGym treat a null party as
     * "nobody was owed anything" and quietly do nothing, which for money
     * already paid out would credit the client out of thin air — so a payee we
     * cannot name is a refusal, not a no-op.
     */
    private static void requirePayee(Object payee, BigDecimal share, String who, Payment payment) {
        if (payee != null || share == null || share.signum() <= 0) return;
        throw new ConflictException("This payment's " + who + " share was already paid out and the "
                + who + " it went to can no longer be identified, so it cannot be refunded here.");
    }

    /**
     * Who the coach's share comes back off. Normally the class's coach, but a
     * suspension takes a coach off their classes (phase_bm), and a share
     * already sent is in that coach's balance however the class stands now —
     * so the marker the suspension left is the payee when the seat is empty.
     */
    private CoachProfile coachToRefund(ClassSchedule schedule) {
        if (schedule.getCoachProfile() != null) return schedule.getCoachProfile();
        if (schedule.getUnassignedSuspendedCoachId() == null) return null;
        return coachProfileRepository.findById(schedule.getUnassignedSuspendedCoachId()).orElse(null);
    }

    /** {@code percentage}% of an amount, to the piastre. */
    private BigDecimal share(BigDecimal amount, BigDecimal percentage) {
        if (amount == null || percentage == null) return BigDecimal.ZERO;
        return amount.multiply(percentage).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** Nothing when the class has no coach on it, or the coach has no agreed
     *  share — either way the gym runs it alone and keeps all of it. */
    private BigDecimal computeCoachShareOfClass(CoachProfile coach, BigDecimal amount) {
        if (coach == null || coach.getGymRevenueSharePercentage() == null) {
            return BigDecimal.ZERO;
        }
        // Stored as the GYM's cut, so the coach's share is the complement.
        BigDecimal coachPercentage = ONE_HUNDRED.subtract(coach.getGymRevenueSharePercentage());
        return amount
                .multiply(coachPercentage)
                .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getByBookingId(Long bookingId) {
        Payment payment = paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("No payment found for booking: " + bookingId));
        return toResponse(payment);
    }

    /** Null if the coach is independent or has no agreed share - i.e. nothing to split.
     *  BigDecimal (not double) for all money math - doubles lose precision
     *  on decimals in ways that cause real, hard-to-spot accounting bugs.
     *  multiply by percentage, divide by 100 to convert "15.00" into a
     *  fraction of the amount; RoundingMode.HALF_UP rounds 0.5 up, the
     *  standard rounding everyone expects for currency. */
    private BigDecimal computeGymPayout(CoachProfile coach, BigDecimal amount) {
        if (coach.getAffiliatedGym() == null || coach.getGymRevenueSharePercentage() == null) {
            return null;
        }
        return amount
                .multiply(coach.getGymRevenueSharePercentage())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getBooking().getId(),
                payment.getAmount(),
                payment.getGymPayoutAmount(),
                payment.getCoachPayoutAmount(),
                payment.getStatus().name()
        );
    }
}
