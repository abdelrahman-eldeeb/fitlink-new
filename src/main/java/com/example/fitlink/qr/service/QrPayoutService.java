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
import com.example.fitlink.payment.model.FinancialSourceType;
import com.example.fitlink.payment.model.FinancialTransactionType;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.model.PayoutEvent;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.payment.repository.FinancialTransactionRepository;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.payment.service.PayoutEventService;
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
 * Admin's "Send money": paying the coach or gym out of admin credit, holding a
 * share, and sending money back to the client.
 *
 * <h2>The rule (owner decisions 2026-09-16, revised 2026-09-25 twice)</h2>
 * A card or credit payment goes into admin credit when the client pays, and
 * nothing releases it but admin. Two normal workflows, kept apart:
 * <ul>
 *   <li><b>Bookings and classes</b> — admin follows the booking's / place's
 *       lifecycle (shown on every row as {@code sourceStatus}) and normally
 *       sends once it is COMPLETED. That is the default, not a gate: admin may
 *       send at any stage — upcoming, active, attended, even a no-show or an
 *       admin cancellation ("admin can do whatever they want", 2026-09-25).
 *       A send before COMPLETED is an <b>override</b>: allowed, flagged on the
 *       row ({@code overrideNeeded}) and recorded as one in payout_events, with
 *       admin's reason when given. It never touches the booking: no status,
 *       no attendance, no scan, no package session, no points.</li>
 *   <li><b>Packages and memberships</b> — payable the moment the payment is
 *       received. Usage (scans, sessions, expiry) is a separate lifecycle and
 *       never holds the payout up.</li>
 * </ul>
 * <b>Eligible is not sent</b> (phase_bt): any share can be put ON HOLD — "coach
 * payment details need verifying" — and Send refuses it until admin releases
 * the hold. A hold changes nothing but that share's payout state.
 *
 * <p>Coach and gym are sent separately ({@link Share}): "Send to coach", "Send
 * to gym", or both at once. Every send writes one ledger row per share
 * (FinancialLedgerService), which the database refuses to write twice, and one
 * payout_events row per share.
 *
 * <p><b>Send to client</b> returns up to what FitLink still holds of the
 * payment (the unsent shares), out of admin credit. It never takes back money
 * a coach or gym was already sent, and never changes the source's status.
 *
 * <h2>Exactly once</h2>
 * Every action takes the payment's (or membership's) row lock first, so a
 * hold, a send and a refund on the same money queue rather than race; the
 * share claims (PaymentRepository.claim*ForRelease, which also refuse a share
 * on hold) and the ledger's unique indexes stay as the guard behind the lock.
 *
 * <p>Two things still refuse a send, because there is nobody legitimate to pay:
 * a suspended coach or gym (their share waits for reinstatement), and a class
 * taken off its suspended coach (no coach to pay; refunded if it is cancelled).
 *
 * <p>Cash never passes through here: nothing of it was ever in admin credit.
 */
@Service
@RequiredArgsConstructor
public class QrPayoutService {

    private static final String REASON = "admin sent a QR-confirmed payment";
    private static final String REASON_TO_CLIENT = "admin sent money back to the client";
    private static final int MAX_REASON = 500;

    private final PaymentRepository paymentRepository;
    private final ClientMembershipRepository membershipRepository;
    private final QrCredentialRepository credentialRepository;
    private final QrCredentialService credentialService;
    private final PaymentService paymentService;
    private final EarningsCreditService earningsCreditService;
    private final com.example.fitlink.token.service.ClientRefunds clientRefunds;
    private final DisputeRepository disputeRepository;
    private final AuditLog auditLog;
    private final com.example.fitlink.payment.service.FinancialLedgerService ledger;
    private final FinancialTransactionRepository transactionRepository;
    private final PayoutEventService events;
    private final com.example.fitlink.payment.service.RefundClosureService refundClosure;
    private final com.example.fitlink.booking.repository.BookingRepository bookingRepository;
    private final com.example.fitlink.schedule.repository.ClassRegistrationRepository registrationRepository;
    private final com.example.fitlink.payment.repository.PayoutEventRepository eventRepository;
    private final com.example.fitlink.token.repository.TokenTransactionRepository tokenTransactions;

    /** Which share a Send, a hold or a release acts on. */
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
     * round 2). Nothing is sent to a suspended account, whatever else is true.
     * The money stays HELD — not refunded, not lost — and the row goes back to
     * READY or LATE_CANCELLATION the moment they are reinstated.
     *
     * <p>Per share (owner decision 2026-09-19): a payment split between a coach
     * and a gym is two shares. With one side suspended, the row's status is the
     * other side's and a Send pays that share alone. The row is PAYEE_SUSPENDED
     * only when every share still owed is a suspended one.
     */
    public static final String PAYEE_SUSPENDED = "PAYEE_SUSPENDED";
    /** Admin put the share on hold (phase_bt). Outranks PAYEE_SUSPENDED: admin's
     *  explicit hold is what must be released first. The row is ON_HOLD when no
     *  share can go and at least one is on hold. */
    public static final String ON_HOLD = "ON_HOLD";
    /** A share already paid on its own, while the other share waits. */
    public static final String SENT = "SENT";
    /**
     * A send of this share is in flight: its PROCESSING row is committed and
     * the money is moving. Not sendable meanwhile (the row lock would queue a
     * second send anyway). Only ever brief — see {@link #STALE_AFTER}.
     */
    public static final String PROCESSING = "PROCESSING";
    /**
     * The last send of this share failed and nothing moved (its transaction
     * rolled back). Still owed and sendable: pressing Send again retries.
     */
    public static final String FAILED = "FAILED";
    /** A PROCESSING with no SENT or FAILED after this long was interrupted
     *  (the process died mid-send; the money rolled back): read as FAILED. */
    static final java.time.Duration STALE_AFTER = java.time.Duration.ofMinutes(2);
    private static final List<String> ATTEMPT_STATES = List.of(PROCESSING, SENT, FAILED);

    /** Everything admin credit is holding for a coach or gym, ready first. */
    @Transactional(readOnly = true)
    public List<PayoutResponse> queue() {
        List<PayoutResponse> rows = new ArrayList<>();
        List<Payment> payments = paymentRepository.findHeldCompleted();
        List<ClientMembership> memberships = membershipRepository.findHeld();
        // One query each for every row's last send attempt, not one per row.
        java.util.Map<String, Attempt> attempts = attempts(
                eventRepository.findByPaymentIdInAndNewStateIn(payments.stream().map(Payment::getId).toList(),
                        ATTEMPT_STATES));
        attempts.putAll(attempts(eventRepository.findByClientMembershipIdInAndNewStateIn(
                memberships.stream().map(ClientMembership::getId).toList(), ATTEMPT_STATES)));
        List<java.util.Map.Entry<Payment, Target>> targets = new ArrayList<>();
        for (Payment payment : payments) {
            Target target = targetFor(payment);
            // No-show and admin-cancelled bookings are listed too since
            // 2026-09-25: admin decides; they show sourceStatus and overrideNeeded.
            if (target == null || classWithoutItsCoach(payment)) continue;
            targets.add(java.util.Map.entry(payment, target));
        }
        // And one query per kind for how many Tokens paid for each row.
        java.util.Map<FinancialSourceType, List<Long>> sources = new java.util.EnumMap<>(FinancialSourceType.class);
        targets.stream().map(java.util.Map.Entry::getValue).forEach(t -> sources.computeIfAbsent(t.sourceType(), k -> new ArrayList<>()).add(t.sourceId()));
        sources.put(FinancialSourceType.MEMBERSHIP, memberships.stream().map(ClientMembership::getId).toList());
        java.util.Map<String, TokenUse> tokens = tokenUse(sources);
        targets.forEach(e -> rows.add(paymentRow(e.getKey(), e.getValue(), attempts, tokens)));
        for (ClientMembership membership : memberships) {
            PayoutResponse row = membershipRow(membership, attempts, tokens);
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
    // A booking an admin closed stays out of the payee's view: normally it is
    // refunded, and it is not the payee's to count on.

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
        return paymentRow(payment, target, attempts(eventRepository.findByPaymentIdInAndNewStateIn(
                List.of(payment.getId()), ATTEMPT_STATES)),
                tokenUse(java.util.Map.of(target.sourceType(), List.of(target.sourceId()))));
    }

    private PayoutResponse paymentRow(Payment payment, Target target, java.util.Map<String, Attempt> attempts,
                                      java.util.Map<String, TokenUse> tokens) {
        boolean late = lateCancellation(payment);
        Money money = new Money(nz(payment.getAmount()), payment.getPaymobTransactionId(),
                nz(payment.getCoachPayoutAmount()), nz(payment.getGymPayoutAmount()), payment.getPaidAt(),
                payment.getCoachReleasedAt(), payment.getGymReleasedAt(),
                payment.getCoachPayoutHeldAt(), payment.getCoachPayoutHoldReason(),
                payment.getGymPayoutHeldAt(), payment.getGymPayoutHoldReason(),
                clientRefundable(payment),
                attempts.get(key("P", payment.getId(), PayoutEvent.Recipient.COACH)),
                attempts.get(key("P", payment.getId(), PayoutEvent.Recipient.GYM)),
                tokens.get(tokenKey(target.sourceType(), target.sourceId())));
        return row("PAYMENT", payment.getId(), target, payment.getClient().getUser().getFullName(),
                money, late, sourceStatus(payment), overrideNeeded(payment, late));
    }

    /**
     * A session an admin marked NO_SHOW or cancelled. Neither moves money by
     * itself (owner decision 2026-09-23): the money stays held until the admin
     * refunds it from the booking — or, since 2026-09-25, sends it anyway as an
     * override. Kept out of the payee's own "waiting" view.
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
            cancelled = payment.getBooking().getStatus() == com.example.fitlink.booking.model.BookingStatus.CANCELLED
                    && !"ADMIN".equals(payment.getBooking().getCancelledBy());
        } else if (payment.getClassRegistration() != null) {
            cancelled = payment.getClassRegistration().getStatus()
                    == com.example.fitlink.schedule.model.RegistrationStatus.CANCELLED
                    && !"ADMIN".equals(payment.getClassRegistration().getCancelledBy());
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

    /**
     * A booking or class place not yet at its normal payout stage: COMPLETED,
     * or the kept half of a late cancellation. Packages and memberships are
     * payable on payment, so never.
     */
    private static boolean overrideNeeded(Payment payment, boolean lateCancellation) {
        if (payment.getBooking() == null && payment.getClassRegistration() == null) return false;
        if (lateCancellation) return false;
        return !"COMPLETED".equals(sourceStatus(payment));
    }

    /** Null when a dispute or admin refunded the whole fee: there is nothing to send. */
    private PayoutResponse membershipRow(ClientMembership membership) {
        return membershipRow(membership, attempts(eventRepository.findByClientMembershipIdInAndNewStateIn(
                List.of(membership.getId()), ATTEMPT_STATES)),
                tokenUse(java.util.Map.of(FinancialSourceType.MEMBERSHIP, List.of(membership.getId()))));
    }

    private PayoutResponse membershipRow(ClientMembership membership, java.util.Map<String, Attempt> attempts,
                                         java.util.Map<String, TokenUse> tokens) {
        BigDecimal payable = membershipPayable(membership);
        if (payable.signum() <= 0) return null;
        Money money = new Money(nz(membership.getPricePaid()), null, BigDecimal.ZERO, payable,
                membership.getPurchasedAt(), null, null, null, null,
                membership.getPayoutHeldAt(), membership.getPayoutHoldReason(), payable,
                null, attempts.get(key("M", membership.getId(), PayoutEvent.Recipient.GYM)),
                tokens.get(tokenKey(FinancialSourceType.MEMBERSHIP, membership.getId())));
        return row("MEMBERSHIP", membership.getId(), membershipTarget(membership),
                membership.getClient().getUser().getFullName(), money, false, membershipStatus(membership), false);
    }

    private Target membershipTarget(ClientMembership membership) {
        return new Target(QrPurpose.MEMBERSHIP, FinancialSourceType.MEMBERSHIP, membership.getId(), null,
                membership.getGym(), membership.getGym(), membership.getMembershipTier().getName(),
                credentialRepository.findUsedByClientMembershipId(membership.getId()));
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

    // ── Send to coach / gym ─────────────────────────────────────────────────

    @Transactional
    public PayoutResponse sendPayment(Long paymentId, Long adminUserId) {
        return sendPayment(paymentId, adminUserId, Share.ALL, null);
    }

    @Transactional
    public PayoutResponse sendPayment(Long paymentId, Long adminUserId, Share share) {
        return sendPayment(paymentId, adminUserId, share, null);
    }

    /**
     * @param reason optional; recorded on the event. Most useful on an override
     *               ("why was this booking paid before completion?").
     */
    @Transactional
    public PayoutResponse sendPayment(Long paymentId, Long adminUserId, Share share, String reason) {
        if (share == null) share = Share.ALL;
        reason = cleanReason(reason);
        // Locked first, so everything below is decided on the row as it is — a
        // refund, a hold or another Send that committed a moment ago is already in it.
        Payment payment = lockedHeldPayment(paymentId);
        Target target = targetFor(payment);
        requireCoachOnClass(payment);
        // Share by share (owner decision 2026-09-19): whatever is still owed,
        // not on hold and not owed to a suspended account goes now.
        boolean coachOwed = nz(payment.getCoachPayoutAmount()).signum() > 0 && payment.getCoachReleasedAt() == null;
        boolean gymOwed = nz(payment.getGymPayoutAmount()).signum() > 0 && payment.getGymReleasedAt() == null;
        boolean coachOnHold = coachOwed && payment.getCoachPayoutHeldAt() != null;
        boolean gymOnHold = gymOwed && payment.getGymPayoutHeldAt() != null;
        boolean wantCoach = share != Share.GYM;
        boolean wantGym = share != Share.COACH;
        if (share == Share.COACH) {
            if (!coachOwed) throw new ConflictException(payment.getCoachReleasedAt() != null
                    ? "The coach's share has already been sent." : "There is no coach share to send.");
            if (coachOnHold) throw onHold("coach");
        }
        if (share == Share.GYM) {
            if (!gymOwed) throw new ConflictException(payment.getGymReleasedAt() != null
                    ? "The gym's share has already been sent." : "There is no gym share to send.");
            if (gymOnHold) throw onHold("gym");
        }
        boolean sendCoach = wantCoach && coachOwed && !coachOnHold && !SuspensionGate.isSuspended(target.coach());
        boolean sendGym = wantGym && gymOwed && !gymOnHold && !SuspensionGate.isSuspended(target.payeeGym());
        if (!sendCoach && !sendGym) {
            if ((wantCoach && coachOnHold) || (wantGym && gymOnHold)) throw onHold(null);
            if ((wantCoach && coachOwed) || (wantGym && gymOwed)) throw suspendedPayee();
            throw new ConflictException("This money has already been sent.");
        }
        // The recipient must exist and be the one this money belongs to:
        // crediting "nobody" would take the money out of admin credit and lose it.
        if (sendCoach && target.coach() == null) {
            throw new ConflictException("There is no coach on this to receive the coach's share.");
        }
        if (sendGym && target.payeeGym() == null) {
            throw new ConflictException("The coach is no longer with a gym, so there is nobody to receive the "
                    + "gym's share. Hold it or send it back to the client.");
        }
        boolean lateCancellation = lateCancellation(payment);
        boolean override = overrideNeeded(payment, lateCancellation);
        QrCredential evidence = lateCancellation ? null : firstValidScan(target);

        PayoutResponse before = paymentRow(payment, target);
        BigDecimal coachAmount = nz(payment.getCoachPayoutAmount());
        BigDecimal gymAmount = nz(payment.getGymPayoutAmount());

        final String why = reason;
        List<java.util.function.Supplier<PayoutEvent.PayoutEventBuilder>> shares = new ArrayList<>();
        if (sendCoach) shares.add(() -> paymentEvent(payment, target, PayoutEvent.Action.SEND_TO_COACH,
                PayoutEvent.Recipient.COACH, coachAmount, before.coachStatus(), null, before.sourceStatus(), why)
                .overridePayout(override));
        if (sendGym) shares.add(() -> paymentEvent(payment, target, PayoutEvent.Action.SEND_TO_GYM,
                PayoutEvent.Recipient.GYM, gymAmount, before.gymStatus(), null, before.sourceStatus(), why)
                .overridePayout(override));
        BigDecimal sent = attempt(shares, () -> {
            BigDecimal moved = paymentService.releaseHeldShares(payment, target.coach(), target.gymArgument(),
                    sendCoach, sendGym);
            if (moved.signum() <= 0) {
                // Lost the claim: another send won, or it was refunded meanwhile.
                throw new ConflictException("This money has already been sent or refunded.");
            }
            if (sendCoach) {
                events.record(shares.get(0).get().previousState(PROCESSING).newState(SENT)
                        .payoutReference(ledgerReference(payment.getId(), FinancialTransactionType.COACH_PAYOUT)));
            }
            if (sendGym) {
                events.record(shares.get(sendCoach ? 1 : 0).get().previousState(PROCESSING).newState(SENT)
                        .payoutReference(ledgerReference(payment.getId(), FinancialTransactionType.GYM_PAYOUT)));
            }
            return moved;
        });
        auditLog.record("payout.sent", "source", "PAYMENT", "paymentId", paymentId,
                "amount", sent, "adminUserId", adminUserId,
                "basis", lateCancellation ? LATE_CANCELLATION : override ? "OVERRIDE" : "NORMAL",
                "scanned", evidence != null, "sourceStatus", before.sourceStatus(),
                "coachShare", sendCoach, "gymShare", sendGym, "reason", reason);
        return sentCopy(before, sent, sendCoach, sendGym);
    }

    @Transactional
    public PayoutResponse sendMembership(Long membershipId, Long adminUserId) {
        return sendMembership(membershipId, adminUserId, null);
    }

    @Transactional
    public PayoutResponse sendMembership(Long membershipId, Long adminUserId, String reason) {
        reason = cleanReason(reason);
        // Locked, so a Send to client or a hold that committed a moment ago is
        // in what is decided here (phase_bt).
        ClientMembership membership = lockedMembership(membershipId);
        if (membership.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("This money has already been sent.");
        }
        if (membership.getPayoutHeldAt() != null) throw onHold("gym");
        Target target = membershipTarget(membership);
        if (SuspensionGate.isSuspended(membership.getGym())) throw suspendedPayee();
        // Payable on payment (2026-09-25): no scan needed, only the gym.

        BigDecimal payable = membershipPayable(membership);
        if (payable.signum() <= 0) {
            throw new ConflictException("This membership was refunded in full, so there is nothing to send.");
        }
        PayoutResponse before = membershipRow(membership);

        final String why = reason;
        java.util.function.Supplier<PayoutEvent.PayoutEventBuilder> share = () -> membershipEvent(membership,
                PayoutEvent.Action.SEND_TO_GYM, PayoutEvent.Recipient.GYM, payable, before.gymStatus(), null, why);
        attempt(List.of(share), () -> {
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
            events.record(share.get().previousState(PROCESSING).newState(SENT)
                    .payoutReference(transactionRepository.findFirstByClientMembershipIdAndTypeOrderByIdDesc(
                            membershipId, FinancialTransactionType.GYM_PAYOUT).map(t -> t.getReference()).orElse(null)));
            return payable;
        });
        auditLog.record("payout.sent", "source", "MEMBERSHIP", "membershipId", membershipId,
                "amount", payable, "adminUserId", adminUserId, "reason", reason);
        return sentCopy(before, payable, false, true);
    }

    // ── Hold / release (phase_bt) ───────────────────────────────────────────

    /**
     * Puts one share (or every share still owed, for ALL) on hold. It stays
     * eligible and visible; Send refuses it until {@link #releasePayment}. The
     * booking, class place or package is not touched.
     */
    @Transactional
    public PayoutResponse holdPayment(Long paymentId, Share share, String reason, Long adminUserId) {
        if (share == null) share = Share.ALL;
        reason = cleanReason(reason);
        Payment payment = lockedHeldPayment(paymentId);
        Target target = targetFor(payment);
        PayoutResponse before = paymentRow(payment, target);
        boolean coachOwed = nz(payment.getCoachPayoutAmount()).signum() > 0 && payment.getCoachReleasedAt() == null;
        boolean gymOwed = nz(payment.getGymPayoutAmount()).signum() > 0 && payment.getGymReleasedAt() == null;
        boolean holdCoach = share != Share.GYM && coachOwed && payment.getCoachPayoutHeldAt() == null;
        boolean holdGym = share != Share.COACH && gymOwed && payment.getGymPayoutHeldAt() == null;
        if (share == Share.COACH && !coachOwed) throw nothingToHold("coach", payment.getCoachReleasedAt() != null);
        if (share == Share.GYM && !gymOwed) throw nothingToHold("gym", payment.getGymReleasedAt() != null);
        if (!holdCoach && !holdGym) {
            throw new ConflictException(coachOwed || gymOwed
                    ? "That is already on hold." : "This money has already been sent.");
        }
        LocalDateTime now = LocalDateTime.now();
        if (holdCoach) {
            payment.setCoachPayoutHeldAt(now);
            payment.setCoachPayoutHeldBy(adminUserId);
            payment.setCoachPayoutHoldReason(reason);
        }
        if (holdGym) {
            payment.setGymPayoutHeldAt(now);
            payment.setGymPayoutHeldBy(adminUserId);
            payment.setGymPayoutHoldReason(reason);
        }
        paymentRepository.saveAndFlush(payment);
        if (holdCoach) {
            events.record(paymentEvent(payment, target, PayoutEvent.Action.HOLD, PayoutEvent.Recipient.COACH,
                    nz(payment.getCoachPayoutAmount()), before.coachStatus(), ON_HOLD, before.sourceStatus(), reason));
        }
        if (holdGym) {
            events.record(paymentEvent(payment, target, PayoutEvent.Action.HOLD, PayoutEvent.Recipient.GYM,
                    nz(payment.getGymPayoutAmount()), before.gymStatus(), ON_HOLD, before.sourceStatus(), reason));
        }
        auditLog.record("payout.held", "paymentId", paymentId, "coachShare", holdCoach, "gymShare", holdGym,
                "adminUserId", adminUserId, "reason", reason);
        return paymentRow(payment, target);
    }

    /** Takes the hold off one share (or every held share, for ALL). Sends nothing. */
    @Transactional
    public PayoutResponse releasePayment(Long paymentId, Share share, String reason, Long adminUserId) {
        if (share == null) share = Share.ALL;
        reason = cleanReason(reason);
        Payment payment = lockedHeldPayment(paymentId);
        Target target = targetFor(payment);
        boolean coachOnHold = payment.getCoachPayoutHeldAt() != null && payment.getCoachReleasedAt() == null;
        boolean gymOnHold = payment.getGymPayoutHeldAt() != null && payment.getGymReleasedAt() == null;
        boolean releaseCoach = share != Share.GYM && coachOnHold;
        boolean releaseGym = share != Share.COACH && gymOnHold;
        if (!releaseCoach && !releaseGym) throw new ConflictException("That is not on hold.");
        String coachHoldReason = payment.getCoachPayoutHoldReason();
        String gymHoldReason = payment.getGymPayoutHoldReason();
        if (releaseCoach) {
            payment.setCoachPayoutHeldAt(null);
            payment.setCoachPayoutHeldBy(null);
            payment.setCoachPayoutHoldReason(null);
        }
        if (releaseGym) {
            payment.setGymPayoutHeldAt(null);
            payment.setGymPayoutHeldBy(null);
            payment.setGymPayoutHoldReason(null);
        }
        paymentRepository.saveAndFlush(payment);
        PayoutResponse after = paymentRow(payment, target);
        if (releaseCoach) {
            events.record(paymentEvent(payment, target, PayoutEvent.Action.RELEASE_HOLD, PayoutEvent.Recipient.COACH,
                    nz(payment.getCoachPayoutAmount()), ON_HOLD, after.coachStatus(), after.sourceStatus(),
                    reason != null ? reason : coachHoldReason));
        }
        if (releaseGym) {
            events.record(paymentEvent(payment, target, PayoutEvent.Action.RELEASE_HOLD, PayoutEvent.Recipient.GYM,
                    nz(payment.getGymPayoutAmount()), ON_HOLD, after.gymStatus(), after.sourceStatus(),
                    reason != null ? reason : gymHoldReason));
        }
        auditLog.record("payout.holdReleased", "paymentId", paymentId, "coachShare", releaseCoach,
                "gymShare", releaseGym, "adminUserId", adminUserId);
        return after;
    }

    @Transactional
    public PayoutResponse holdMembership(Long membershipId, String reason, Long adminUserId) {
        reason = cleanReason(reason);
        ClientMembership membership = lockedMembership(membershipId);
        if (membership.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("This money has already been sent.");
        }
        if (membershipPayable(membership).signum() <= 0) {
            throw new ConflictException("This membership was refunded in full, so there is nothing to hold.");
        }
        if (membership.getPayoutHeldAt() != null) throw new ConflictException("That is already on hold.");
        PayoutResponse before = membershipRow(membership);
        membership.setPayoutHeldAt(LocalDateTime.now());
        membership.setPayoutHeldBy(adminUserId);
        membership.setPayoutHoldReason(reason);
        membershipRepository.saveAndFlush(membership);
        events.record(membershipEvent(membership, PayoutEvent.Action.HOLD, PayoutEvent.Recipient.GYM,
                membershipPayable(membership), before.gymStatus(), ON_HOLD, reason));
        auditLog.record("payout.held", "membershipId", membershipId, "adminUserId", adminUserId, "reason", reason);
        return membershipRow(membership);
    }

    @Transactional
    public PayoutResponse releaseMembership(Long membershipId, String reason, Long adminUserId) {
        reason = cleanReason(reason);
        ClientMembership membership = lockedMembership(membershipId);
        if (membership.getSettlementStatus() != SettlementStatus.HELD || membership.getPayoutHeldAt() == null) {
            throw new ConflictException("That is not on hold.");
        }
        String holdReason = membership.getPayoutHoldReason();
        membership.setPayoutHeldAt(null);
        membership.setPayoutHeldBy(null);
        membership.setPayoutHoldReason(null);
        membershipRepository.saveAndFlush(membership);
        PayoutResponse after = membershipRow(membership);
        events.record(membershipEvent(membership, PayoutEvent.Action.RELEASE_HOLD, PayoutEvent.Recipient.GYM,
                membershipPayable(membership), ON_HOLD, after == null ? null : after.gymStatus(),
                reason != null ? reason : holdReason));
        auditLog.record("payout.holdReleased", "membershipId", membershipId, "adminUserId", adminUserId);
        return after;
    }

    // ── Send to client (phase_bt) ───────────────────────────────────────────

    /**
     * Up to what FitLink still holds of this payment, back to the client's My
     * Credit. A share on hold can be returned (that is often why it was held);
     * a share already sent cannot — that money is the coach's or gym's now.
     * The booking, class place or package keeps its status, attendance and
     * sessions.
     */
    @Transactional
    public PayoutResponse sendPaymentToClient(Long paymentId, BigDecimal amount, String reason, Long adminUserId) {
        final String why = requireReason(reason);
        // A full refund cancels the booking or class place, which locks it.
        // Take that lock before the payment's, in the same order the booking
        // and class paths do (entity, then payment), so the two cannot deadlock.
        // Ids only: loading the Payment here would cache it, and the locked
        // read below would then hand back that stale copy, not the row as it
        // is once the lock is ours (a race test caught a share sent meanwhile
        // being refunded again).
        Long bookingId = paymentRepository.findBookingIdOf(paymentId);
        Long registrationId = bookingId == null ? paymentRepository.findClassRegistrationIdOf(paymentId) : null;
        if (bookingId != null) bookingRepository.findByIdForUpdate(bookingId);
        else if (registrationId != null) registrationRepository.findByIdForUpdate(registrationId);
        Payment payment = lockedHeldPayment(paymentId);
        Target target = targetFor(payment);
        if (payment.getClient() == null) {
            throw new ConflictException("This payment has no client to send money back to.");
        }
        PayoutResponse before = paymentRow(payment, target);
        // Refused before any attempt is recorded: a bad amount is not a failed send.
        if (amount == null || amount.signum() <= 0) throw new ConflictException("Enter an amount to send to the client.");
        final BigDecimal asked = com.example.fitlink.payment.service.PaymentServiceImpl.toPiastres(amount);
        if (asked.compareTo(before.clientRefundable()) > 0) {
            throw new ConflictException("FitLink holds only EGP " + before.clientRefundable() + " of this payment, "
                    + "so at most that can be sent to the client.");
        }
        java.util.function.Supplier<PayoutEvent.PayoutEventBuilder> toClient = () -> paymentEvent(payment, target,
                PayoutEvent.Action.SEND_TO_CLIENT, PayoutEvent.Recipient.CLIENT, asked, before.status(), null,
                before.sourceStatus(), why);
        attempt(List.of(toClient), () -> {
            var refund = paymentService.refundHeldPortion(payment, asked, target.coach(), target.payeeGym(),
                    REASON_TO_CLIENT);
            clientRefunds.payment(payment, refund.amount(), "an admin sent money back to you");
            boolean full = payment.getStatus() == PaymentStatus.REFUNDED;
            events.record(toClient.get().previousState(PROCESSING).newState(full ? "REFUNDED" : "PARTLY_REFUNDED")
                    .payoutReference(refund.reference()));
            // A refunded thing does not stay usable (owner, 2026-09-25).
            refundClosure.closeIfFullyRefunded(payment);
            return refund.amount();
        });
        auditLog.record("payout.sentToClient", "paymentId", paymentId, "amount", asked,
                "adminUserId", adminUserId, "reason", why);
        return paymentRow(payment, target);
    }

    @Transactional
    public PayoutResponse sendMembershipToClient(Long membershipId, BigDecimal amount, String reason, Long adminUserId) {
        reason = requireReason(reason);
        ClientMembership membership = lockedMembership(membershipId);
        if (membership.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("The fee was already sent to the gym, so FitLink holds nothing of it.");
        }
        BigDecimal payable = membershipPayable(membership);
        if (amount == null || amount.signum() <= 0) {
            throw new ConflictException("Enter an amount to send to the client.");
        }
        amount = com.example.fitlink.payment.service.PaymentServiceImpl.toPiastres(amount);
        if (amount.compareTo(payable) > 0) {
            throw new ConflictException("FitLink holds only EGP " + payable + " of this membership, so at most "
                    + "that can be sent to the client.");
        }
        PayoutResponse before = membershipRow(membership);
        final BigDecimal asked = amount;
        final String why = reason;
        java.util.function.Supplier<PayoutEvent.PayoutEventBuilder> toClient = () -> membershipEvent(membership,
                PayoutEvent.Action.SEND_TO_CLIENT, PayoutEvent.Recipient.CLIENT, asked, before.status(), null, why);
        attempt(List.of(toClient), () -> {
            membership.setAdminRefundedAmount(nz(membership.getAdminRefundedAmount()).add(asked));
            membershipRepository.saveAndFlush(membership);
            earningsCreditService.debitPlatform(asked, REASON_TO_CLIENT);
            String reference = ledger.membershipRefund(membership, asked);
            clientRefunds.membership(membership, asked, "an admin sent money back to you");
            boolean full = asked.compareTo(payable) == 0;
            events.record(toClient.get().previousState(PROCESSING).newState(full ? "REFUNDED" : "PARTLY_REFUNDED")
                    .payoutReference(reference));
            // Nothing left of the fee: the membership ends (owner, 2026-09-25).
            if (full) refundClosure.closeMembership(membership);
            return asked;
        });
        auditLog.record("payout.sentToClient", "membershipId", membershipId, "amount", amount,
                "adminUserId", adminUserId, "reason", reason);
        return membershipRow(membership);
    }

    // ── who is paid, and the proof they may be ──────────────────────────────

    /**
     * @param coach       the coach side, as releaseHeldPayment wants it
     * @param gymArgument the gym releaseHeldPayment is given: the class's gym for
     *                    a class (gym-led), null for coach-led sessions and
     *                    packages, where the coach's own affiliation is paid
     * @param payeeGym    the gym actually credited, for display
     */
    private record Target(QrPurpose purpose, FinancialSourceType sourceType, Long sourceId,
                          CoachProfile coach, Gym gymArgument, Gym payeeGym,
                          String itemLabel, List<QrCredential> scans) {}

    /** The money side of a queue row. */
    private record Money(BigDecimal amountPaid, String paymentReference,
                         BigDecimal coachAmount, BigDecimal gymAmount, LocalDateTime paidAt,
                         LocalDateTime coachSentAt, LocalDateTime gymSentAt,
                         LocalDateTime coachHeldAt, String coachHoldReason,
                         LocalDateTime gymHeldAt, String gymHoldReason,
                         BigDecimal clientRefundable,
                         Attempt coachAttempt, Attempt gymAttempt,
                         TokenUse tokens) {}

    /** Tokens paid for one thing bought, and Tokens handed back for it since. */
    private record TokenUse(int paid, int refunded) {}

    private static String tokenKey(FinancialSourceType type, Long id) {
        return type.name() + ":" + id;
    }

    /** What each purchase was paid in Tokens, by {@link #tokenKey}; absent
     *  when it was paid by card. One query per kind of purchase. */
    private java.util.Map<String, TokenUse> tokenUse(java.util.Map<FinancialSourceType, List<Long>> sources) {
        java.util.Map<String, TokenUse> out = new java.util.HashMap<>();
        sources.forEach((type, ids) -> {
            if (ids.isEmpty()) return;
            var referenceType = switch (type) {
                case BOOKING -> com.example.fitlink.token.model.TokenTransaction.ReferenceType.BOOKING;
                case CLASS -> com.example.fitlink.token.model.TokenTransaction.ReferenceType.CLASS_REGISTRATION;
                case PACKAGE -> com.example.fitlink.token.model.TokenTransaction.ReferenceType.CLIENT_PACKAGE;
                case MEMBERSHIP -> com.example.fitlink.token.model.TokenTransaction.ReferenceType.CLIENT_MEMBERSHIP;
                case TOKENS -> null;
            };
            if (referenceType == null) return;
            for (var t : tokenTransactions.findSpendsAndRefunds(referenceType, ids)) {
                boolean paid = t.getType() == com.example.fitlink.token.model.TokenTransaction.Type.PAYMENT;
                out.merge(tokenKey(type, t.getReferenceId()),
                        paid ? new TokenUse(-t.getAmount(), 0) : new TokenUse(0, t.getAmount()),
                        (a, b) -> new TokenUse(a.paid() + b.paid(), a.refunded() + b.refunded()));
            }
        });
        // A refund with no payment beside it cannot happen; keep only real Token purchases.
        out.values().removeIf(u -> u.paid() <= 0);
        return out;
    }

    /** A share's last send attempt: PROCESSING, SENT or FAILED, when, and why it failed. */
    private record Attempt(String state, LocalDateTime at, String failure) {
        /** PROCESSING while fresh, FAILED once failed or stale; null when it went through. */
        String effective(LocalDateTime now) {
            if (SENT.equals(state)) return null;
            if (PROCESSING.equals(state) && at.isAfter(now.minus(STALE_AFTER))) return PROCESSING;
            return FAILED;
        }

        String failureMessage() {
            return FAILED.equals(state) ? failure : "Interrupted before it finished — nothing was moved.";
        }
    }

    /** Latest attempt per share, keyed P|M:id:RECIPIENT. */
    private static java.util.Map<String, Attempt> attempts(List<PayoutEvent> rows) {
        java.util.Map<String, PayoutEvent> latest = new java.util.HashMap<>();
        for (PayoutEvent e : rows) {
            if (e.getRecipientType() == PayoutEvent.Recipient.CLIENT) continue;
            String k = e.getPaymentId() != null ? key("P", e.getPaymentId(), e.getRecipientType())
                    : key("M", e.getClientMembershipId(), e.getRecipientType());
            latest.merge(k, e, (a, b) -> a.getId() > b.getId() ? a : b);
        }
        java.util.Map<String, Attempt> out = new java.util.HashMap<>();
        latest.forEach((k, e) -> out.put(k, new Attempt(e.getNewState(), e.getCreatedAt(), e.getFailureReason())));
        return out;
    }

    private static String key(String kind, Long id, PayoutEvent.Recipient recipient) {
        return kind + ":" + id + ":" + recipient.name();
    }

    /**
     * A send as an attempt (owner, 2026-09-25: PROCESSING and FAILED are
     * states). One PROCESSING row per share is committed on its own first, so it
     * is on record whatever happens next; {@code work} moves the money and
     * writes the SENT rows in the caller's transaction. If {@code work} throws,
     * that transaction rolls back — nothing moved — and a FAILED row per share
     * is committed on its own with the cause. A refusal (409) keeps its message;
     * anything unexpected becomes a 409 that says the send failed and can be
     * retried, never a raw 500.
     */
    private <T> T attempt(List<java.util.function.Supplier<PayoutEvent.PayoutEventBuilder>> shares,
                          java.util.function.Supplier<T> work) {
        for (var share : shares) events.recordAlone(share.get().newState(PROCESSING));
        try {
            return work.get();
        } catch (RuntimeException e) {
            boolean refusal = e instanceof ConflictException || e instanceof IllegalArgumentException
                    || e instanceof ResourceNotFoundException;
            String cause = refusal ? e.getMessage() : "Unexpected error (" + e.getClass().getSimpleName() + ")";
            String failure = cause == null ? "Failed" : cause.length() > 500 ? cause.substring(0, 500) : cause;
            for (var share : shares) {
                events.recordAlone(share.get().previousState(PROCESSING).newState(FAILED).failureReason(failure));
            }
            auditLog.record("payout.failed", "shares", shares.size(), "cause", failure);
            if (refusal) throw e;
            throw new ConflictException("The payout failed and nothing was moved. It is marked FAILED — try again.");
        }
    }

    /** Mirrors QrSettlementService's old release calls exactly — same parties,
     *  same split — so moving the payout to admin changed when, not who. */
    private Target targetFor(Payment payment) {
        if (payment.getBooking() != null) {
            var booking = payment.getBooking();
            CoachProfile coach = booking.getCoach();
            return new Target(QrPurpose.SESSION, FinancialSourceType.BOOKING, booking.getId(),
                    coach, null, coach == null ? null : coach.getAffiliatedGym(),
                    "Session on " + booking.getAvailabilitySlot().getSlotDate(),
                    credentialRepository.findUsedByBookingId(booking.getId()));
        }
        if (payment.getClassRegistration() != null) {
            var schedule = payment.getClassRegistration().getClassSchedule();
            return new Target(QrPurpose.CLASS, FinancialSourceType.CLASS, payment.getClassRegistration().getId(),
                    schedule.getCoachProfile(), schedule.getGym(), schedule.getGym(),
                    schedule.getClassName(),
                    credentialRepository.findUsedByClassRegistrationId(payment.getClassRegistration().getId()));
        }
        if (payment.getClientPackage() != null) {
            var clientPackage = payment.getClientPackage();
            CoachProfile coach = clientPackage.getCoach();
            return new Target(QrPurpose.PACKAGE, FinancialSourceType.PACKAGE, clientPackage.getId(),
                    coach, null, coach == null ? null : coach.getAffiliatedGym(),
                    clientPackage.getCoachPackage().getName(),
                    credentialRepository.findUsedByClientPackageId(clientPackage.getId()));
        }
        return null;
    }

    /** The payment, locked, and still money FitLink holds for a booking, class
     *  place or package. */
    private Payment lockedHeldPayment(Long paymentId) {
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        if (targetFor(payment) == null) {
            throw new ConflictException("This payment is not a booking, class or package payment.");
        }
        if (payment.getStatus() != PaymentStatus.COMPLETED) {
            // Never received, failed or refunded: there is no money to act on.
            throw new ConflictException(payment.getStatus() == PaymentStatus.REFUNDED
                    ? "This payment was refunded, so there is nothing to send."
                    : "This payment has not been received, so there is nothing to send.");
        }
        if (payment.getSettlementStatus() != SettlementStatus.HELD) {
            throw new ConflictException("This money has already been sent.");
        }
        return payment;
    }

    private ClientMembership lockedMembership(Long membershipId) {
        ClientMembership membership = membershipRepository.findByIdForUpdate(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found: " + membershipId));
        if (membership.getPaymentConfirmationStatus()
                != com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED) {
            throw new ConflictException("This membership has not been paid, so there is nothing to send.");
        }
        return membership;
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

    /** Read after the lock, so a class the no-coach job cancelled a moment ago
     *  (it locks this row too) is seen as cancelled. */
    private static void requireCoachOnClass(Payment payment) {
        if (!classWithoutItsCoach(payment)) return;
        throw new ConflictException(payment.getClassRegistration().getClassSchedule().getCancelledNoCoachAt() != null
                ? "This class was cancelled because it had no coach, so its money can't be sent. "
                    + "Refund it from Classes cancelled for no coach."
                : "This class is waiting for the gym to assign a new coach, so its money can't be sent yet.");
    }

    private QrCredential firstValidScan(Target target) {
        return target.scans().stream().filter(credentialService::scannedByBookedEntity).findFirst().orElse(null);
    }

    /**
     * Refused only when every share still owed is owed to a suspended account.
     * Suspension is read at Send time: the status on the admin's screen decides
     * nothing.
     */
    private static ConflictException suspendedPayee() {
        return new ConflictException("The coach or gym this is paid to is suspended, so it can't be sent. "
                + "The money stays held and can be sent once they are reinstated.");
    }

    private static ConflictException onHold(String who) {
        return new ConflictException((who == null ? "This money is" : "The " + who + "'s share is")
                + " on hold. Release the hold before sending it.");
    }

    private static ConflictException nothingToHold(String who, boolean sent) {
        return new ConflictException(sent ? "The " + who + "'s share has already been sent."
                : "There is no " + who + " share to hold.");
    }

    /**
     * One queue row, share by share. A share is SENT once it went on its own,
     * ON_HOLD while admin holds it, PAYEE_SUSPENDED while its payee is
     * suspended, and otherwise READY (or LATE_CANCELLATION). The row's own
     * status is READY/LATE_CANCELLATION while any share can go now, else
     * ON_HOLD if one is held, else PAYEE_SUSPENDED.
     */
    private PayoutResponse row(String source, Long id, Target target, String clientName, Money m,
                               boolean lateCancellation, String sourceStatus, boolean overrideNeeded) {
        // The scan is shown, not required (2026-09-25).
        QrCredential evidence = lateCancellation ? null : firstValidScan(target);
        String baseStatus = lateCancellation ? LATE_CANCELLATION : READY;
        boolean coachOwed = m.coachAmount().signum() > 0 && m.coachSentAt() == null;
        boolean gymOwed = m.gymAmount().signum() > 0 && m.gymSentAt() == null;
        boolean coachOnHold = coachOwed && m.coachHeldAt() != null;
        boolean gymOnHold = gymOwed && m.gymHeldAt() != null;
        boolean coachSuspended = coachOwed && !coachOnHold && SuspensionGate.isSuspended(target.coach());
        boolean gymSuspended = gymOwed && !gymOnHold && SuspensionGate.isSuspended(target.payeeGym());
        LocalDateTime now = LocalDateTime.now();
        String coachAttempt = coachOwed && !coachOnHold && !coachSuspended && m.coachAttempt() != null
                ? m.coachAttempt().effective(now) : null;
        String gymAttempt = gymOwed && !gymOnHold && !gymSuspended && m.gymAttempt() != null
                ? m.gymAttempt().effective(now) : null;
        boolean coachSendable = coachOwed && !coachOnHold && !coachSuspended && !PROCESSING.equals(coachAttempt);
        boolean gymSendable = gymOwed && !gymOnHold && !gymSuspended && !PROCESSING.equals(gymAttempt);
        boolean anySendable = coachSendable || gymSendable;
        // Sendable now: READY (or the late-cancel fee) unless every sendable
        // share's last attempt failed — then FAILED, which is a retry.
        boolean onlyFailed = anySendable && (!coachSendable || FAILED.equals(coachAttempt))
                && (!gymSendable || FAILED.equals(gymAttempt));
        String status = anySendable ? (onlyFailed ? FAILED : baseStatus)
                : PROCESSING.equals(coachAttempt) || PROCESSING.equals(gymAttempt) ? PROCESSING
                : coachOnHold || gymOnHold ? ON_HOLD
                : coachSuspended || gymSuspended ? PAYEE_SUSPENDED : baseStatus;
        QrCredential shown = lateCancellation ? null : evidence != null ? evidence
                : target.scans().isEmpty() ? null : target.scans().get(0);
        boolean coachPaid = target.coach() != null && m.coachAmount().signum() > 0;
        boolean gymPaid = target.payeeGym() != null && m.gymAmount().signum() > 0;
        return new PayoutResponse(
                source, id, target.purpose().name(), clientName, target.itemLabel(),
                coachPaid ? target.coach().getUser().getFullName() : null,
                coachPaid ? m.coachAmount() : BigDecimal.ZERO,
                gymPaid ? target.payeeGym().getBusinessName() : null,
                gymPaid ? m.gymAmount() : BigDecimal.ZERO,
                (coachOwed ? m.coachAmount() : BigDecimal.ZERO).add(gymOwed ? m.gymAmount() : BigDecimal.ZERO),
                status, READY.equals(status) || LATE_CANCELLATION.equals(status) || FAILED.equals(status), false,
                shown == null ? null : String.valueOf(shown.getUsedAt()),
                shown == null || shown.getUsedBy() == null ? null : shown.getUsedBy().getFullName(),
                m.paidAt() == null ? null : m.paidAt().toString(),
                !coachPaid ? null : !coachOwed ? SENT : coachOnHold ? ON_HOLD : coachSuspended ? PAYEE_SUSPENDED
                        : coachAttempt != null ? coachAttempt : baseStatus,
                !gymPaid ? null : !gymOwed ? SENT : gymOnHold ? ON_HOLD : gymSuspended ? PAYEE_SUSPENDED
                        : gymAttempt != null ? gymAttempt : baseStatus,
                sourceStatus, target.purpose() == QrPurpose.PACKAGE || target.purpose() == QrPurpose.MEMBERSHIP
                        ? "ON_PAYMENT" : "ADMIN_DECIDES",
                target.sourceType().name(), target.sourceId(), m.amountPaid(), m.paymentReference(),
                str(coachOnHold ? m.coachHeldAt() : null), coachOnHold ? m.coachHoldReason() : null,
                str(gymOnHold ? m.gymHeldAt() : null), gymOnHold ? m.gymHoldReason() : null,
                str(m.coachSentAt()), str(m.gymSentAt()),
                overrideNeeded, m.clientRefundable(),
                FAILED.equals(coachAttempt) ? m.coachAttempt().failureMessage() : null,
                FAILED.equals(gymAttempt) ? m.gymAttempt().failureMessage() : null,
                coachPaid ? target.coach().getId() : null,
                gymPaid ? target.payeeGym().getId() : null,
                m.tokens() == null ? null : m.tokens().paid(),
                m.tokens() == null ? null : m.tokens().refunded());
    }

    /** The reply to a Send: what it paid, and each share as it now stands. */
    private static PayoutResponse sentCopy(PayoutResponse r, BigDecimal sent, boolean coachSent, boolean gymSent) {
        String now = LocalDateTime.now().toString();
        return new PayoutResponse(r.source(), r.id(), r.purpose(), r.clientName(), r.itemLabel(),
                r.coachName(), r.coachAmount(), r.gymName(), r.gymAmount(), sent,
                SENT, false, true, r.scannedAt(), r.scannedByName(), r.paidAt(),
                coachSent && r.coachStatus() != null ? SENT : r.coachStatus(),
                gymSent && r.gymStatus() != null ? SENT : r.gymStatus(),
                r.sourceStatus(), r.payoutModel(), r.sourceType(), r.sourceId(), r.amountPaid(),
                r.paymentReference(), r.coachHeldAt(), r.coachHoldReason(), r.gymHeldAt(), r.gymHoldReason(),
                coachSent ? now : r.coachSentAt(), gymSent ? now : r.gymSentAt(), r.overrideNeeded(),
                r.clientRefundable().subtract(sent).max(BigDecimal.ZERO),
                coachSent ? null : r.coachPayoutError(), gymSent ? null : r.gymPayoutError(),
                r.coachProfileId(), r.gymId(), r.tokensPaid(), r.tokensRefunded());
    }

    // ── events ──────────────────────────────────────────────────────────────

    private static PayoutEvent.PayoutEventBuilder paymentEvent(Payment payment, Target target, PayoutEvent.Action action,
                                                              PayoutEvent.Recipient recipient, BigDecimal amount,
                                                              String previousState, String newState,
                                                              String sourceStatus, String reason) {
        return PayoutEvent.builder()
                .action(action)
                .sourceType(target.sourceType())
                .sourceId(target.sourceId())
                .paymentId(payment.getId())
                .recipientType(recipient)
                .clientProfileId(payment.getClient() == null ? null : payment.getClient().getId())
                .coachProfileId(target.coach() == null ? null : target.coach().getId())
                .gymId(target.payeeGym() == null ? null : target.payeeGym().getId())
                .amount(amount)
                .previousState(previousState)
                .newState(newState)
                .sourceStatus(sourceStatus)
                .reason(reason)
                .paymentReference(payment.getPaymobTransactionId());
    }

    private PayoutEvent.PayoutEventBuilder membershipEvent(ClientMembership membership, PayoutEvent.Action action,
                                                           PayoutEvent.Recipient recipient, BigDecimal amount,
                                                           String previousState, String newState, String reason) {
        return PayoutEvent.builder()
                .action(action)
                .sourceType(FinancialSourceType.MEMBERSHIP)
                .sourceId(membership.getId())
                .clientMembershipId(membership.getId())
                .recipientType(recipient)
                .clientProfileId(membership.getClient() == null ? null : membership.getClient().getId())
                .gymId(membership.getGym() == null ? null : membership.getGym().getId())
                .amount(amount)
                .previousState(previousState)
                .newState(newState)
                .sourceStatus(membershipStatus(membership))
                .reason(reason);
    }

    private String ledgerReference(Long paymentId, FinancialTransactionType type) {
        return transactionRepository.findFirstByPaymentIdAndTypeOrderByIdDesc(paymentId, type)
                .map(t -> t.getReference()).orElse(null);
    }

    // ── money helpers ───────────────────────────────────────────────────────

    /**
     * What admin credit still holds for a membership: the fee less any dispute
     * refund and any Send to client taken while it was held (both come out of
     * admin credit, not off the gym, since the gym never had it).
     */
    private BigDecimal membershipPayable(ClientMembership membership) {
        BigDecimal refunded = disputeRepository.findByClientMembershipId(membership.getId())
                .filter(d -> Boolean.TRUE.equals(d.getRefundIssued()))
                .map(Dispute::getRefundAmount)
                .orElse(BigDecimal.ZERO);
        return nz(membership.getPricePaid()).subtract(nz(refunded)).subtract(nz(membership.getAdminRefundedAmount()));
    }

    /** What FitLink still holds of a payment: its shares not yet sent. */
    private static BigDecimal clientRefundable(Payment payment) {
        if (payment.getStatus() != PaymentStatus.COMPLETED || payment.getSettlementStatus() != SettlementStatus.HELD) {
            return BigDecimal.ZERO;
        }
        return (payment.getCoachReleasedAt() == null ? nz(payment.getCoachPayoutAmount()) : BigDecimal.ZERO)
                .add(payment.getGymReleasedAt() == null ? nz(payment.getGymPayoutAmount()) : BigDecimal.ZERO);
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

    private static String cleanReason(String reason) {
        if (reason == null || reason.isBlank()) return null;
        String r = reason.strip();
        if (r.length() > MAX_REASON) throw new IllegalArgumentException("The reason is too long (500 characters at most).");
        return r;
    }

    private static String requireReason(String reason) {
        String r = cleanReason(reason);
        if (r == null) throw new IllegalArgumentException("Say why the client is being sent this money.");
        return r;
    }

    private static String str(LocalDateTime t) {
        return t == null ? null : t.toString();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
