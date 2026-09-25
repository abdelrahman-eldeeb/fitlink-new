package com.example.fitlink.qr.service;

import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.SuspensionGate;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.qr.dto.QrDtos.PayoutResponse;
import com.example.fitlink.qr.dto.QrDtos.WaitingPayoutResponse;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.CoachProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin's "Send money": paying the coach or gym out of admin credit.
 *
 * <h2>The rule (owner decisions 2026-09-16, revised 2026-09-25)</h2>
 * A card or credit payment goes into admin credit when the client pays, and
 * nothing releases it but admin. Two financial models, kept apart:
 * <ul>
 *   <li><b>Bookings and classes</b> — admin follows the booking's / place's
 *       lifecycle (shown on every row as {@code sourceStatus}) and sends when
 *       they judge it due. No scan is required any more (2026-09-25: "admin can
 *       send whenever, admin just manually follows state procedure"). A place
 *       an admin cancelled or no-showed is still out: its money is refunded
 *       from Bookings, never sent.</li>
 *   <li><b>Packages and memberships</b> — payable the moment the payment is
 *       received. Usage (scans, sessions, expiry) is a separate lifecycle and
 *       never holds the payout up.</li>
 * </ul>
 * Coach and gym are sent separately ({@link Share}): "Send to coach", "Send to
 * gym", or both at once. Every send writes one ledger row per share
 * (FinancialLedgerService), which the database refuses to write twice.
 *
 * <h2>Exactly once</h2>
 * Payments go through PaymentService.releaseHeldPayment, whose conditional
 * UPDATE lets one caller win. Memberships have no payment row, so they get the
 * same guard on their own row (ClientMembershipRepository.claimForRelease).
 * Two admins pressing Send together pay out once; the other is told it was
 * already sent. When one side is suspended the other side's share goes on its
 * own (PaymentService.releaseHeldShares), claimed per share the same way, so
 * each share is paid exactly once too.
 *
 * <p>Cash never passes through here: nothing of it was ever in admin credit.
 *
 * <p>One exception to the scan rule: the kept half of a late client
 * cancellation ({@link #LATE_CANCELLATION}) is sendable without a scan, because
 * the visit it pays for will never happen.
 */
@Service
@RequiredArgsConstructor
public class QrPayoutService {

    private static final String REASON = "admin sent a QR-confirmed payment";

    private final PaymentRepository paymentRepository;
    private final ClientMembershipRepository membershipRepository;
    private final QrCredentialRepository credentialRepository;
    private final QrCredentialService credentialService;
    private final PaymentService paymentService;
    private final EarningsCreditService earningsCreditService;
    private final DisputeRepository disputeRepository;
    private final AuditLog auditLog;
    private final com.example.fitlink.payment.service.FinancialLedgerService ledger;

    /** Which share a Send pays. */
    public enum Share { COACH, GYM, ALL }

    /** Status of a queue row: sendable now. */
    public static final String READY = "READY";
    /**
     * The client cancelled inside two hours: half came back to them, and the
     * kept half is the coach's and gym's late-cancellation fee. There will never
     * be a scan, so it is sendable without one (owner decision 2026-09-18).
     * For a class the gym then cancels with somebody else still on it, the half
     * goes back to the client instead (LateCancellationFees): the payment is
     * REFUNDED, so it leaves this queue and a Send loses the claim.
     */
    public static final String LATE_CANCELLATION = "LATE_CANCELLATION";
    /**
     * The coach or gym it would be paid to is suspended (owner rule 2026-09-18,
     * round 2). Outranks every other status: nothing is sent to a suspended
     * account, whatever else is true. The money stays HELD — not refunded, not
     * lost — and the row goes back to READY or LATE_CANCELLATION the moment
     * they are reinstated.
     *
     * <p>Per share (owner decision 2026-09-19): a payment split between a coach
     * and a gym is two shares. With one side suspended, the row's status is the
     * other side's — READY or LATE_CANCELLATION — and a Send pays that share
     * alone; the suspended side's share ({@code coachStatus}/{@code gymStatus}
     * PAYEE_SUSPENDED) stays HELD and the row stays in the queue for it. The row
     * is PAYEE_SUSPENDED only when every share still held is a suspended one.
     */
    public static final String PAYEE_SUSPENDED = "PAYEE_SUSPENDED";
    /** A share already paid on its own, while the other share waits. */
    public static final String SENT = "SENT";

    /** Everything admin credit is holding for a coach or gym, ready first. */
    @Transactional(readOnly = true)
    public List<PayoutResponse> queue() {
        List<PayoutResponse> rows = new ArrayList<>();
        for (Payment payment : paymentRepository.findHeldCompleted()) {
            Target target = targetFor(payment);
            if (target == null || classWithoutItsCoach(payment) || bookingClosedByAdmin(payment)) continue;
            rows.add(paymentRow(payment, target));
        }
        for (ClientMembership membership : membershipRepository.findHeld()) {
            PayoutResponse row = membershipRow(membership);
            if (row != null) rows.add(row);
        }
        rows.sort((a, b) -> Boolean.compare(!a.readyToSend(), !b.readyToSend()));
        return rows;
    }

    // ── the same queue, as the coach or gym it is owed to sees it ───────────
    //
    // Once a scan stopped paying anyone, a coach's earnings showed nothing until
    // admin pressed Send, and nothing said why. These answer "what is admin
    // credit holding for me, and is it only waiting on admin?" — the same rows
    // and statuses the admin queue shows, so the two views cannot disagree.

    /** Held money owed to one coach — their share only, with its own status —
     *  ready first. A share already sent on its own is not waiting. */
    @Transactional(readOnly = true)
    public List<WaitingPayoutResponse> waitingForCoach(Long coachProfileId) {
        List<WaitingPayoutResponse> rows = new ArrayList<>();
        for (Payment payment : paymentRepository.findHeldCompletedForCoach(coachProfileId)) {
            Target target = targetFor(payment);
            if (target == null || target.coach() == null || classWithoutItsCoach(payment) || bookingClosedByAdmin(payment)
                    || !coachProfileId.equals(target.coach().getId())) continue;
            BigDecimal share = nz(payment.getCoachPayoutAmount());
            if (share.signum() <= 0 || payment.getCoachReleasedAt() != null) continue;
            PayoutResponse row = paymentRow(payment, target);
            rows.add(waiting(row, share, row.coachStatus()));
        }
        return readyFirst(rows);
    }

    /** Held money owed to one gym — its share only — ready first. */
    @Transactional(readOnly = true)
    public List<WaitingPayoutResponse> waitingForGym(Long gymId) {
        List<WaitingPayoutResponse> rows = new ArrayList<>();
        for (Payment payment : paymentRepository.findHeldCompletedForGym(gymId)) {
            Target target = targetFor(payment);
            if (target == null || target.payeeGym() == null || classWithoutItsCoach(payment) || bookingClosedByAdmin(payment)
                    || !gymId.equals(target.payeeGym().getId())) continue;
            BigDecimal share = nz(payment.getGymPayoutAmount());
            if (share.signum() <= 0 || payment.getGymReleasedAt() != null) continue;
            PayoutResponse row = paymentRow(payment, target);
            rows.add(waiting(row, share, row.gymStatus()));
        }
        for (ClientMembership membership : membershipRepository.findHeldByGymId(gymId)) {
            PayoutResponse row = membershipRow(membership);
            if (row != null) rows.add(waiting(row, row.gymAmount(), row.status()));
        }
        return readyFirst(rows);
    }

    private PayoutResponse paymentRow(Payment payment, Target target) {
        return row("PAYMENT", payment.getId(), target, payment.getClient().getUser().getFullName(),
                nz(payment.getCoachPayoutAmount()), nz(payment.getGymPayoutAmount()), payment.getPaidAt(),
                payment.getCoachReleasedAt() != null, payment.getGymReleasedAt() != null,
                lateCancellation(payment), sourceStatus(payment));
    }

    /**
     * A session an admin marked NO_SHOW or cancelled. Neither moves money by
     * itself (owner decision 2026-09-23): the money stays held until the admin
     * refunds it from the booking, and it is never the coach's to be sent —
     * even when the booking was scanned before it was cancelled.
     */
    private static boolean bookingClosedByAdmin(Payment payment) {
        var booking = payment.getBooking();
        if (booking != null) {
            return booking.getStatus() == com.example.fitlink.booking.model.BookingStatus.NO_SHOW
                    || (booking.getStatus() == com.example.fitlink.booking.model.BookingStatus.CANCELLED
                        && "ADMIN".equals(booking.getCancelledBy()));
        }
        // The same for a class place (phase_bp).
        var reg = payment.getClassRegistration();
        if (reg == null) return false;
        return reg.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.NO_SHOW
                || (reg.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.CANCELLED
                    && "ADMIN".equals(reg.getCancelledBy()));
    }

    /**
     * A held payment whose session or class place the client cancelled. Only a
     * late cancel leaves one behind: an early cancel, a coach or gym cancel and a
     * full dispute refund all refund 100%, which marks the payment REFUNDED and
     * takes it out of the held queue.
     */
    private static boolean lateCancellation(Payment payment) {
        boolean cancelled;
        if (payment.getBooking() != null) {
            cancelled = payment.getBooking().getStatus() == com.example.fitlink.booking.model.BookingStatus.CANCELLED;
        } else if (payment.getClassRegistration() != null) {
            cancelled = payment.getClassRegistration().getStatus()
                    == com.example.fitlink.schedule.model.RegistrationStatus.CANCELLED;
        } else {
            return false;
        }
        // Cancelled is not enough: a cancellation that failed to reverse the
        // payment would otherwise pay the provider on top of refunding the
        // client (RV-01). A late cancel always leaves the split partly reversed
        // — the client's half taken off it — so require that as well.
        BigDecimal remaining = nz(payment.getCoachPayoutAmount()).add(nz(payment.getGymPayoutAmount()));
        return cancelled && remaining.compareTo(nz(payment.getAmount())) < 0;
    }

    /** Null when a dispute refunded the whole fee: there is nothing to send. */
    private PayoutResponse membershipRow(ClientMembership membership) {
        BigDecimal payable = membershipPayable(membership);
        if (payable.signum() <= 0) return null;
        Target target = new Target(QrPurpose.MEMBERSHIP, null, membership.getGym(),
                membership.getGym(),
                membership.getMembershipTier().getName(),
                credentialRepository.findUsedByClientMembershipId(membership.getId()));
        return row("MEMBERSHIP", membership.getId(), target,
                membership.getClient().getUser().getFullName(),
                BigDecimal.ZERO, payable, membership.getPurchasedAt(), false, false, false,
                membershipStatus(membership));
    }

    /** {@code status} is the viewer's own share's, not the row's: a coach
     *  whose gym is suspended is READY, and the other way round. */
    private static WaitingPayoutResponse waiting(PayoutResponse r, BigDecimal share, String status) {
        return new WaitingPayoutResponse(r.source(), r.id(), r.purpose(), r.clientName(), r.itemLabel(),
                share, status, r.scannedAt(), r.paidAt());
    }

    private static List<WaitingPayoutResponse> readyFirst(List<WaitingPayoutResponse> rows) {
        rows.sort((a, b) -> Boolean.compare(!READY.equals(a.status()), !READY.equals(b.status())));
        return rows;
    }

    @Transactional
    public PayoutResponse sendPayment(Long paymentId, Long adminUserId) {
        return sendPayment(paymentId, adminUserId, Share.ALL);
    }

    @Transactional
    public PayoutResponse sendPayment(Long paymentId, Long adminUserId, Share share) {
        if (share == null) share = Share.ALL;
        // Locked first, so everything below is decided on the row as it is — a
        // refund or another Send that committed a moment ago is already in it.
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        Target target = targetFor(payment);
        if (target == null) {
            throw new ConflictException("This payment is not paid out through a QR scan.");
        }
        if (payment.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("This money has already been sent.");
        }
        // Read after the lock, so a class the no-coach job cancelled a moment
        // ago (it locks this row too) is seen as cancelled.
        if (classWithoutItsCoach(payment)) {
            throw new ConflictException(payment.getClassRegistration().getClassSchedule().getCancelledNoCoachAt() != null
                    ? "This class was cancelled because it had no coach, so its money can't be sent. "
                        + "Refund it from Classes cancelled for no coach."
                    : "This class is waiting for the gym to assign a new coach, so its money can't be sent yet.");
        }
        if (bookingClosedByAdmin(payment)) {
            boolean noShow = payment.getBooking() != null
                    ? payment.getBooking().getStatus() == com.example.fitlink.booking.model.BookingStatus.NO_SHOW
                    : payment.getClassRegistration().getStatus()
                            == com.example.fitlink.schedule.model.RegistrationStatus.NO_SHOW;
            throw new ConflictException("This " + (payment.getBooking() != null ? "booking" : "class place")
                    + " was marked "
                    + (noShow ? "as a no-show" : "cancelled by an admin")
                    + ", so its money can't be sent. Refund it from Bookings if the client is owed it.");
        }
        // Share by share (owner decision 2026-09-19): whatever is still held
        // and not owed to a suspended account goes now; a suspended party's
        // share waits for reinstatement.
        boolean coachHeld = nz(payment.getCoachPayoutAmount()).signum() > 0 && payment.getCoachReleasedAt() == null;
        boolean gymHeld = nz(payment.getGymPayoutAmount()).signum() > 0 && payment.getGymReleasedAt() == null;
        boolean wantCoach = share != Share.GYM;
        boolean wantGym = share != Share.COACH;
        if (share == Share.COACH && !coachHeld) {
            throw new ConflictException(payment.getCoachReleasedAt() != null
                    ? "The coach's share has already been sent." : "There is no coach share to send.");
        }
        if (share == Share.GYM && !gymHeld) {
            throw new ConflictException(payment.getGymReleasedAt() != null
                    ? "The gym's share has already been sent." : "There is no gym share to send.");
        }
        boolean sendCoach = wantCoach && coachHeld && !SuspensionGate.isSuspended(target.coach());
        boolean sendGym = wantGym && gymHeld && !SuspensionGate.isSuspended(target.payeeGym());
        if (!sendCoach && !sendGym) {
            if ((wantCoach && coachHeld) || (wantGym && gymHeld)) throw suspendedPayee();
            throw new ConflictException("This money has already been sent.");
        }
        boolean lateCancellation = lateCancellation(payment);
        QrCredential evidence = lateCancellation ? null : firstValidScan(target);

        PayoutResponse before = paymentRow(payment, target);

        BigDecimal sent = paymentService.releaseHeldShares(payment, target.coach(), target.gymArgument(),
                sendCoach, sendGym);
        if (sent.signum() <= 0) {
            // Lost the claim: another send won, or it was refunded meanwhile.
            throw new ConflictException("This money has already been sent or refunded.");
        }
        if (lateCancellation) {
            auditLog.record("payout.sent", "source", "PAYMENT", "paymentId", paymentId,
                    "amount", sent, "adminUserId", adminUserId, "basis", LATE_CANCELLATION,
                    "coachShare", sendCoach, "gymShare", sendGym);
        } else {
            auditLog.record("payout.sent", "source", "PAYMENT", "paymentId", paymentId,
                    "amount", sent, "adminUserId", adminUserId,
                    "scanned", evidence != null, "sourceStatus", before.sourceStatus(),
                    "coachShare", sendCoach, "gymShare", sendGym);
        }
        return sentCopy(before, sent, sendCoach, sendGym);
    }

    @Transactional
    public PayoutResponse sendMembership(Long membershipId, Long adminUserId) {
        ClientMembership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found: " + membershipId));
        if (membership.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("This money has already been sent.");
        }
        Target target = new Target(QrPurpose.MEMBERSHIP, null, membership.getGym(), membership.getGym(),
                membership.getMembershipTier().getName(),
                credentialRepository.findUsedByClientMembershipId(membershipId));
        if (SuspensionGate.isSuspended(membership.getGym())) throw suspendedPayee();
        // Payable on payment (2026-09-25): no scan needed, only the gym.

        BigDecimal payable = membershipPayable(membership);
        if (payable.signum() <= 0) {
            throw new ConflictException("This membership was refunded in full, so there is nothing to send.");
        }
        PayoutResponse before = row("MEMBERSHIP", membershipId, target,
                membership.getClient().getUser().getFullName(), BigDecimal.ZERO, payable,
                membership.getPurchasedAt(), false, false, false, membershipStatus(membership));

        LocalDateTime now = LocalDateTime.now();
        if (membershipRepository.claimForRelease(membershipId, now) == 0) {
            throw new ConflictException("This money has already been sent.");
        }
        // Keep the managed copy in step with the row just won, so a later flush
        // cannot write HELD back over it.
        membership.setSettlementStatus(SettlementStatus.RELEASED);
        membership.setReleasedAt(now);
        earningsCreditService.debitPlatform(payable, REASON);
        earningsCreditService.creditGym(membership.getGym(), payable, "a membership was paid for");
        ledger.membershipPayout(membership, payable);
        auditLog.record("payout.sent", "source", "MEMBERSHIP", "membershipId", membershipId,
                "amount", payable, "adminUserId", adminUserId);
        return sentCopy(before, payable, false, true);
    }

    // ── who is paid, and the proof they may be ──────────────────────────────

    /**
     * @param coach       the coach side, as releaseHeldPayment wants it
     * @param gymArgument the gym releaseHeldPayment is given: the class's gym for
     *                    a class (gym-led), null for coach-led sessions and
     *                    packages, where the coach's own affiliation is paid
     * @param payeeGym    the gym actually credited, for display
     */
    private record Target(QrPurpose purpose, CoachProfile coach, Gym gymArgument, Gym payeeGym,
                          String itemLabel, List<QrCredential> scans) {}

    /** Mirrors QrSettlementService's old release calls exactly — same parties,
     *  same split — so moving the payout to admin changed when, not who. */
    private Target targetFor(Payment payment) {
        if (payment.getBooking() != null) {
            var booking = payment.getBooking();
            CoachProfile coach = booking.getCoach();
            return new Target(QrPurpose.SESSION, coach, null, coach == null ? null : coach.getAffiliatedGym(),
                    "Session on " + booking.getAvailabilitySlot().getSlotDate(),
                    credentialRepository.findUsedByBookingId(booking.getId()));
        }
        if (payment.getClassRegistration() != null) {
            var schedule = payment.getClassRegistration().getClassSchedule();
            return new Target(QrPurpose.CLASS, schedule.getCoachProfile(), schedule.getGym(), schedule.getGym(),
                    schedule.getClassName(),
                    credentialRepository.findUsedByClassRegistrationId(payment.getClassRegistration().getId()));
        }
        if (payment.getClientPackage() != null) {
            var clientPackage = payment.getClientPackage();
            CoachProfile coach = clientPackage.getCoach();
            return new Target(QrPurpose.PACKAGE, coach, null, coach == null ? null : coach.getAffiliatedGym(),
                    clientPackage.getCoachPackage().getName(),
                    credentialRepository.findUsedByClientPackageId(clientPackage.getId()));
        }
        return null;
    }

    /**
     * A class taken off a suspended coach (needs_new_coach) pays nobody: until
     * the gym assigns a coach there is nobody to pay the coach's share to and
     * no class yet, and once the job cancelled it for having no coach its money
     * is admin's to refund, never to send (owner decision 2026-09-20; phase_bl,
     * ClassNoCoachRefundService). A cancelled one keeps the flag for good.
     */
    private static boolean classWithoutItsCoach(Payment payment) {
        return payment.getClassRegistration() != null
                && Boolean.TRUE.equals(payment.getClassRegistration().getClassSchedule().getNeedsNewCoach());
    }

    private QrCredential firstValidScan(Target target) {
        return target.scans().stream().filter(credentialService::scannedByBookedEntity).findFirst().orElse(null);
    }

    /**
     * Refused only when every share still held is owed to a suspended account.
     * Suspension is read at Send time, like the scan check: the status on the
     * admin's screen decides nothing.
     */
    private static ConflictException suspendedPayee() {
        return new ConflictException("The coach or gym this is paid to is suspended, so it can't be sent. "
                + "The money stays held and can be sent once they are reinstated.");
    }

    /**
     * One queue row, share by share. A share is SENT once it went on its own,
     * PAYEE_SUSPENDED while its payee is suspended, and otherwise whatever the
     * row's scan status is. The row's own status is that scan status while any
     * share can go now, and PAYEE_SUSPENDED when only suspended shares are left.
     */
    private PayoutResponse row(String source, Long id, Target target, String clientName,
                               BigDecimal coachAmount, BigDecimal gymAmount, LocalDateTime paidAt,
                               boolean coachSent, boolean gymSent, boolean lateCancellation,
                               String sourceStatus) {
        // The scan is shown, not required (2026-09-25).
        QrCredential evidence = lateCancellation ? null : firstValidScan(target);
        String scanStatus = lateCancellation ? LATE_CANCELLATION : READY;
        boolean coachHeld = coachAmount.signum() > 0 && !coachSent;
        boolean gymHeld = gymAmount.signum() > 0 && !gymSent;
        boolean coachSuspended = coachHeld && SuspensionGate.isSuspended(target.coach());
        boolean gymSuspended = gymHeld && SuspensionGate.isSuspended(target.payeeGym());
        boolean anySendable = (coachHeld && !coachSuspended) || (gymHeld && !gymSuspended);
        String status = !anySendable && (coachSuspended || gymSuspended) ? PAYEE_SUSPENDED : scanStatus;
        QrCredential shown = lateCancellation ? null : evidence != null ? evidence
                : target.scans().isEmpty() ? null : target.scans().get(0);
        boolean coachPaid = target.coach() != null && coachAmount.signum() > 0;
        boolean gymPaid = target.payeeGym() != null && gymAmount.signum() > 0;
        return new PayoutResponse(
                source, id, target.purpose().name(), clientName, target.itemLabel(),
                coachPaid ? target.coach().getUser().getFullName() : null,
                coachPaid ? coachAmount : BigDecimal.ZERO,
                gymPaid ? target.payeeGym().getBusinessName() : null,
                gymPaid ? gymAmount : BigDecimal.ZERO,
                (coachHeld ? coachAmount : BigDecimal.ZERO).add(gymHeld ? gymAmount : BigDecimal.ZERO),
                status, READY.equals(status) || LATE_CANCELLATION.equals(status), false,
                shown == null ? null : String.valueOf(shown.getUsedAt()),
                shown == null || shown.getUsedBy() == null ? null : shown.getUsedBy().getFullName(),
                paidAt == null ? null : paidAt.toString(),
                !coachPaid ? null : coachSent ? SENT : coachSuspended ? PAYEE_SUSPENDED : scanStatus,
                !gymPaid ? null : gymSent ? SENT : gymSuspended ? PAYEE_SUSPENDED : scanStatus,
                sourceStatus, target.purpose() == QrPurpose.PACKAGE || target.purpose() == QrPurpose.MEMBERSHIP
                        ? "ON_PAYMENT" : "ADMIN_DECIDES");
    }

    /** The reply to a Send: what it paid, and each share as it now stands. */
    private static PayoutResponse sentCopy(PayoutResponse r, BigDecimal sent, boolean coachSent, boolean gymSent) {
        return new PayoutResponse(r.source(), r.id(), r.purpose(), r.clientName(), r.itemLabel(),
                r.coachName(), r.coachAmount(), r.gymName(), r.gymAmount(), sent,
                SENT, false, true, r.scannedAt(), r.scannedByName(), r.paidAt(),
                coachSent && r.coachStatus() != null ? SENT : r.coachStatus(),
                gymSent && r.gymStatus() != null ? SENT : r.gymStatus(),
                r.sourceStatus(), r.payoutModel());
    }

    /**
     * What admin credit still holds for a membership: the fee less any dispute
     * refund taken while it was held (DisputeServiceImpl takes that out of
     * admin credit, not off the gym, since the gym never had it).
     */
    private BigDecimal membershipPayable(ClientMembership membership) {
        BigDecimal refunded = disputeRepository.findByClientMembershipId(membership.getId())
                .filter(d -> Boolean.TRUE.equals(d.getRefundIssued()))
                .map(Dispute::getRefundAmount)
                .orElse(BigDecimal.ZERO);
        return nz(membership.getPricePaid()).subtract(nz(refunded));
    }

    /**
     * Where the thing paid for stands, for admin to follow: a booking's or class
     * place's lifecycle (UPCOMING … COMPLETED, CANCELLED, NO_SHOW), a package's
     * or membership's ACTIVE / EXPIRED. Shown, never a gate.
     */
    private static String sourceStatus(Payment payment) {
        if (payment.getBooking() != null) {
            return com.example.fitlink.booking.model.BookingLifecycleStatus.of(payment.getBooking()).name();
        }
        if (payment.getClassRegistration() != null) {
            return com.example.fitlink.booking.model.BookingLifecycleStatus.of(payment.getClassRegistration()).name();
        }
        var cp = payment.getClientPackage();
        if (cp == null) return null;
        boolean expired = (cp.getExpiresAt() != null && cp.getExpiresAt().isBefore(LocalDateTime.now()))
                || (cp.getSessionsRemaining() != null && cp.getSessionsRemaining() <= 0);
        return expired ? "EXPIRED" : "ACTIVE";
    }

    private static String membershipStatus(ClientMembership m) {
        return m.getExpiresAt() != null && m.getExpiresAt().isBefore(LocalDateTime.now()) ? "EXPIRED" : "ACTIVE";
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
