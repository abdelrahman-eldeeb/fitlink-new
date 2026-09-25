package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.SettlementStatus;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.schedule.model.ClassRegistration;

import java.math.BigDecimal;

public interface PaymentService {

    PaymentResponse getByBookingId(Long bookingId);

    /**
     * Books the money for a session, at the moment it actually lands.
     *
     * That moment differs by method: a card or credit booking settles as it is
     * made, while cash settles only when the coach or gym confirms they were
     * handed it. Both call this; nothing else writes a session payment, which
     * is what keeps unpaid cash out of the earnings reports.
     *
     * Silent no-op when there is nothing to book — a prepaid booking (package
     * or membership, already counted at purchase) or one already recorded.
     */
    void recordSessionPayment(Booking booking);

    /**
     * The same, but saying where the money lands.
     *
     * <p>RELEASED is the historical behaviour and what cash uses. HELD parks the
     * amount in the platform's account until the transaction's QR credential is
     * scanned — the split is still computed and recorded, only the spending of
     * it waits.
     */
    void recordSessionPayment(Booking booking, SettlementStatus settlement);

    /** Takes a recorded session payment back out of the reports when the client
     *  is actually refunded. Revenue queries only count COMPLETED. */
    void refundSessionPayment(Booking booking);

    /**
     * Books a package purchase and splits it, at the moment the package
     * becomes usable — on purchase for a card payment, on the coach or gym
     * confirming receipt for a cash one. The same points that award loyalty
     * points, for the same reason: money that may never arrive isn't revenue.
     *
     * An affiliated coach's package is split on the gym's agreed percentage,
     * exactly as their sessions are; an independent coach keeps all of it.
     * Idempotent — a cash package can be confirmed from more than one place.
     */
    void recordPackagePayment(ClientPackage clientPackage);

    /** As above, choosing whether the money is spendable now or held for a scan. */
    void recordPackagePayment(ClientPackage clientPackage, SettlementStatus settlement);

    /**
     * Books a class place and splits it, at the moment the money is real — on
     * registration for a card payment, on the gym confirming receipt (or the
     * sweeper auto-confirming) for a cash one.
     *
     * The split runs the opposite way to a session or a package. Those are the
     * coach's to sell, so the coach keeps what's left after the gym's cut; a
     * class is the gym's, and the coach is staffed onto it, so the coach
     * receives their agreed share and the gym keeps the rest. A class with no
     * coach assigned is entirely the gym's.
     *
     * Silent no-op when there's nothing to book — a membership already paid for
     * the place, the class is free, or the place is already recorded.
     */
    void recordClassPayment(ClassRegistration registration);

    /** As above, choosing whether the money is spendable now or held for a scan. */
    void recordClassPayment(ClassRegistration registration, SettlementStatus settlement);

    /** Takes a class payment back out of the reports when the place stops being
     *  revenue — cancelled, or the cash never arrived. */
    void refundClassPayment(Long registrationId);

    /**
     * What the client actually handed over for a booking, class place or
     * package — the recorded payment's amount, or zero when no payment was ever
     * completed (a prepaid booking, a free class, cash that never arrived).
     *
     * This is the only honest answer to "how much do we owe back": a booking's
     * price, a class's list price and a package's sticker price all diverge
     * from it once a promo code, a covering membership or an unconfirmed cash
     * payment is involved.
     */
    BigDecimal amountPaidForBooking(Long bookingId);

    BigDecimal amountPaidForClassRegistration(Long registrationId);

    BigDecimal amountPaidForPackage(Long clientPackageId);

    /**
     * Reverses part of a recorded payment, returning the exact EGP the client
     * is owed for it.
     *
     * {@code percentage} is 0 < p <= 100 — an admin settling a half-valid
     * complaint at 40% takes 40% off the coach and 40% off the gym, and the two
     * are made to add up to the client's figure to the piastre rather than
     * being rounded independently. At 100% the payment is marked REFUNDED and
     * both payout sides go to zero; below that the row stays COMPLETED with its
     * payouts reduced, so every earnings report reads net without knowing this
     * happened. The {@code amount} column is never touched — it is the gross
     * the client was charged, and stays the record of that.
     *
     * Zero, and no reversal, when there is no completed payment to reverse.
     */
    BigDecimal refundPortionOfSessionPayment(Booking booking, BigDecimal percentage);

    BigDecimal refundPortionOfClassPayment(Long registrationId, BigDecimal percentage);

    BigDecimal refundPortionOfPackagePayment(ClientPackage clientPackage, BigDecimal percentage);

    /**
     * A client cancelled a session they had already paid for (card or credit).
     * More than two hours ahead the whole payment comes back; inside two hours
     * half of it does (owner decision 2026-09-18). The refund is credited to the
     * client here. The half that is kept stays in the payment's split, still
     * held, for admin to send to the coach and gym like any other held payout.
     *
     * @return what was credited back — zero when nothing was paid up front
     *         (cash, package, membership), which the caller treats as "owes a
     *         fee" instead
     */
    BigDecimal refundClientCancellation(Booking booking);

    /** The class-place counterpart of {@link #refundClientCancellation(Booking)}. */
    BigDecimal refundClientClassCancellation(ClassRegistration registration);

    /**
     * Hands a late class cancellation's kept half back, because the gym went on
     * to cancel a class other people were still on (owner rule 2026-09-18, see
     * LateCancellationFees). Only while the half is still held: the payment is
     * then marked REFUNDED, which takes it off admin's Send money and the gym's
     * waiting list, and a Send that raced it loses the claim.
     *
     * <p>The client is not credited here; the caller credits what comes back.
     *
     * @return what the client is owed — zero when there is nothing held to
     *         return: already refunded (a retry), or already sent to the gym,
     *         which is logged for admin rather than taken back off the gym
     */
    BigDecimal refundHeldLateCancellationFee(Long registrationId);

    /**
     * The group-session counterpart (owner rule 2026-09-18, round 2): the coach
     * went on to cancel a group session other people were still booked into.
     * Same lock, same idempotency, same "already sent is logged, not clawed
     * back" as {@link #refundHeldLateCancellationFee(Long)}.
     */
    BigDecimal refundHeldLateCancellationFeeForBooking(Long bookingId);

    /**
     * Moves a held payment out of the platform's holding account and into the
     * balances of whoever earned it, on the split the row already carries.
     *
     * <p>Idempotent on the payment's settlement status, so a retried scan pays
     * out once. Returns what was actually released — zero when the payment was
     * not held, or was refunded before it ever got here.
     *
     * @param gym the gym for a gym-led (class) payment; null for a coach-led
     *            one, where the gym comes off the coach's affiliation.
     */
    BigDecimal releaseHeldPayment(Payment payment, CoachProfile coach, Gym gym);

    /**
     * {@link #releaseHeldPayment} for chosen shares only (owner decision
     * 2026-09-19): admin's Send pays the side that is not suspended and leaves
     * the suspended side's share HELD for after reinstatement. Each share is
     * claimed on its own (claimCoachShareForRelease / claimGymShareForRelease),
     * so it is paid exactly once however many Sends race; the payment becomes
     * RELEASED when its last share goes. With both shares chosen and neither
     * sent before, this is exactly {@link #releaseHeldPayment}.
     *
     * @return what was actually sent — zero when nothing chosen was still held
     */
    BigDecimal releaseHeldShares(Payment payment, CoachProfile coach, Gym gym,
                                 boolean coachShare, boolean gymShare);

    /** What {@link #refundHeldPortion} gave back, and its ledger reference. */
    record HeldRefund(BigDecimal amount, String reference) {}

    /**
     * Admin's "Send to client" (phase_bt): {@code amount} of a held payment back
     * to the client, taken only out of shares still held in admin credit —
     * never off a coach or gym already paid — split across those shares in
     * proportion. Changes nothing but money: the booking, class place or package
     * keeps its status. The caller holds the payment's row lock, credits the
     * client and records the event.
     *
     * @throws ConflictException when nothing is held or {@code amount} is more
     *         than is still held
     */
    HeldRefund refundHeldPortion(Payment payment, BigDecimal amount, CoachProfile coach, Gym gym, String reason);
}
