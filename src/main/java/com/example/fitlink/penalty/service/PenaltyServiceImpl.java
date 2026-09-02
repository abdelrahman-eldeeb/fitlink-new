package com.example.fitlink.penalty.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.CancellationWindow;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyBalanceResponse;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyChargeResponse;
import com.example.fitlink.penalty.model.PenaltyCharge;
import com.example.fitlink.penalty.model.PenaltyPayerType;
import com.example.fitlink.payment.model.Payment;
import com.example.fitlink.payment.model.PaymentPayerType;
import com.example.fitlink.payment.model.PaymentPurpose;
import com.example.fitlink.payment.model.PaymentStatus;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.workout.repository.WorkoutPlanRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.service.ClassRegistrationServiceImpl;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** US-22a/US-22b. */
@Service
@RequiredArgsConstructor
public class PenaltyServiceImpl implements PenaltyService {

    /** US-22a — one named constant so the rate is a one-line change later. */
    static final BigDecimal PENALTY_RATE = new BigDecimal("0.50");

    /** US-58a — flat fee, independent of session price or timing. */
    static final BigDecimal COACH_CANCELLATION_PENALTY = new BigDecimal("100.00");

    /** US-62b — flat fee, only charged when deactivation happens late (see
     *  CancellationWindow), unlike the coach one which is always charged. */
    static final BigDecimal GYM_CLASS_DEACTIVATION_PENALTY = new BigDecimal("100.00");

    private final PenaltyChargeRepository penaltyChargeRepository;
    private final PaymentRepository paymentRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final WorkoutPlanRepository workoutPlanRepository;
    private final SessionPricingResolver sessionPricing;
    private final com.example.fitlink.payment.service.EarningsCreditService earningsCreditService;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public void chargeForLateBookingCancellation(Booking booking) {
        if (!CancellationWindow.isWithinPenaltyWindow(booking.getScheduledStart())) return;
        // Prepaid access — the client already paid for the package or membership
        // up front, so there is no session fee to take a cancellation cut of.
        // Stated explicitly rather than relying on the booking's zero price,
        // so the exemption survives any change to how prepaid bookings are priced.
        if (booking.getClientPackage() != null || booking.getClientMembership() != null) return;

        CoachProfile coach = booking.getCoach();
        BigDecimal compensation = charge(booking.getClient(), booking.getPrice(), booking, null, coach, null);
        if (compensation == null) return;

        notificationService.notify(coach.getUser().getId(), "Late cancellation",
                "A client cancelled a session with you within 2 hours of the start time. "
                        + "EGP " + compensation + " has been credited to your account to compensate you.",
                "penalty.lateCancellationCoach", java.util.Map.of("amount", String.valueOf(compensation)));
    }

    @Override
    @Transactional
    public void chargeForLateClassCancellation(ClassRegistration registration) {
        ClassSchedule schedule = registration.getClassSchedule();
        LocalDateTime classStart = LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime());
        if (!CancellationWindow.isWithinPenaltyWindow(classStart)) return;
        // Prepaid access — the membership was already paid for up front, so
        // there is no class fee to take a cancellation cut of. Same exemption
        // prepaid bookings get in chargeForLateBookingCancellation.
        if (registration.getClientMembership() != null) return;

        BigDecimal price = ClassRegistrationServiceImpl.amountDue(registration);
        Gym gym = schedule.getGym();
        BigDecimal compensation = charge(registration.getClient(), price, null, registration, null, gym);
        if (compensation == null) return;

        notificationService.notify(gym.getManager().getId(), "Late cancellation",
                "A client cancelled a class registration within 2 hours of the start time. "
                        + "EGP " + compensation + " has been credited to your gym to compensate you.",
                "penalty.lateCancellationGym", java.util.Map.of("amount", String.valueOf(compensation)));
    }

    /** Returns the fee charged (and credited to the counterparty), or null when
     *  the booking/class was free and there was nothing to charge. */
    private BigDecimal charge(ClientProfile client, BigDecimal price, Booking booking,
                              ClassRegistration registration, CoachProfile coach, Gym gym) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) return null;
        return applyCharge(client, price.multiply(PENALTY_RATE), booking, registration, coach, gym,
                "Late cancellation fee",
                "You cancelled within 2 hours of the start time, so a penalty fee of EGP "
                        + price.multiply(PENALTY_RATE) + " was added to your account.",
                "penalty.lateCancellationClient",
                java.util.Map.of("amount", String.valueOf(price.multiply(PENALTY_RATE))));
    }

    /**
     * Moves `amount` from the client to whoever lost out, records the charge and
     * tells the client why.
     *
     * Split out from charge() because unpaid cash is not a percentage of
     * anything — the penalty is the money that never arrived, in full.
     */
    private BigDecimal applyCharge(ClientProfile client, BigDecimal amount, Booking booking,
                                   ClassRegistration registration, CoachProfile coach, Gym gym,
                                   String notificationTitle, String notificationBody,
                                   String messageKey, java.util.Map<String, String> params) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return null;
        // Through EarningsCreditService rather than set-then-save: the balance
        // is moved by the database, because two of these landing on one coach at
        // once used to lose one of them (§0.2a 2, BalanceLostUpdateIT).
        earningsCreditService.moveClient(client, amount.negate());

        // The fee exists to compensate whoever lost the slot, so the same amount
        // moves across to them — a coach for a booking, the gym for a class.
        // Without this the charge was only ever a debit and the "to compensate
        // you" notification was not backed by any actual credit.
        earningsCreditService.moveCoach(coach, amount);
        earningsCreditService.moveGym(gym, amount);

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .client(client)
                .payerType(PenaltyPayerType.CLIENT)
                .booking(booking)
                .classRegistration(registration)
                .coach(coach)
                .gym(gym)
                .amount(amount)
                .build());

        notificationService.notify(client.getUser().getId(), notificationTitle, notificationBody,
                messageKey, params);
        return amount;
    }

    /**
     * The client took a session on cash and never paid. The penalty is the whole
     * unpaid amount rather than the usual cancellation percentage: this is not a
     * late change of mind, it is money owed for a slot that was held and a coach
     * whose time was blocked out.
     */
    @Override
    @Transactional
    public void chargeForUnpaidCashSession(Booking booking) {
        BigDecimal owed = booking.getPrice();
        CoachProfile coach = booking.getCoach();
        BigDecimal amount = applyCharge(booking.getClient(), owed, booking, null, coach, null,
                "Unpaid cash fee",
                "Your cash payment of EGP " + owed + " for the session on "
                        + booking.getScheduledStart().toLocalDate()
                        + " was never received, so it has been charged to your account.",
                "penalty.unpaidCashSessionClient",
                java.util.Map.of("amount", String.valueOf(owed),
                        "date", String.valueOf(booking.getScheduledStart().toLocalDate())));
        if (amount == null || coach == null) return;

        notificationService.notify(coach.getUser().getId(), "Unpaid cash recovered",
                "A client did not pay cash for their session. EGP " + amount
                        + " has been credited to your account to cover it.",
                "penalty.unpaidCashCoach", java.util.Map.of("amount", String.valueOf(amount)));
    }

    /**
     * An online session is the plan — there is no room, no equipment handed
     * over, nothing but the programme the coach was supposed to write. Ending
     * one without a plan means the client got nothing, so the coach is charged
     * the price of that session and the client is made whole.
     *
     * How they are made whole depends on what they paid with. Money (or a
     * time-based package, where the session isn't a countable unit) comes back
     * as credit. A session-count package gets the session itself back — putting
     * cash into an account that was never charged cash would hand the client
     * more than they lost.
     */
    @Override
    @Transactional
    public void chargeCoachForMissingOnlinePlan(Booking booking) {
        if (booking.getAvailabilitySlot() == null
                || booking.getAvailabilitySlot().getDeliveryMode() != DeliveryMode.ONLINE) return;
        if (workoutPlanRepository.findByBookingId(booking.getId()).isPresent()) return;

        CoachProfile coach = booking.getCoach();
        ClientProfile client = booking.getClient();
        ClientPackage pkg = booking.getClientPackage();

        boolean sessionCountPackage = pkg != null
                && pkg.getCoachPackage().getPackageType() == PackageType.SESSION_COUNT;

        if (sessionCountPackage) {
            // Hand the session back rather than money: this booking consumed a
            // credit the client never got the benefit of.
            //
            // Capped at what they actually bought. consumeSessionIfApplicable
            // clamps at zero, so on an already-empty package the decrement is a
            // no-op while this +1 is not — without the cap that pair would mint
            // a credit out of nothing.
            int purchased = pkg.getCoachPackage().getSessionCount() != null
                    ? pkg.getCoachPackage().getSessionCount() : Integer.MAX_VALUE;
            int current = pkg.getSessionsRemaining() == null ? 0 : pkg.getSessionsRemaining();
            pkg.setSessionsRemaining(Math.min(purchased, current + 1));
            clientPackageRepository.save(pkg);

            notificationService.notify(client.getUser().getId(), "Session credit returned",
                    "Your online session had no workout plan, so the session has been "
                            + "returned to your package.",
                "penalty.sessionCreditReturnedClient", java.util.Map.of());
            notificationService.notify(coach.getUser().getId(), "Session returned to client",
                    "An online session you ran had no workout plan, so the client's session "
                            + "credit was returned.",
                "penalty.sessionCreditReturnedCoach", java.util.Map.of());
            return;
        }

        BigDecimal amount = sessionPricing.resolve(
                coach, sessionPricing.sessionTypeIdFor(DeliveryMode.ONLINE));
        if (amount == null || amount.signum() <= 0) return;

        earningsCreditService.moveCoach(coach, amount.negate());
        earningsCreditService.moveClient(client, amount);

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .client(client)
                .payerType(PenaltyPayerType.COACH)
                .booking(booking)
                .coach(coach)
                .amount(amount)
                .build());

        notificationService.notify(client.getUser().getId(), "Refund for missing workout plan",
                "Your online session had no workout plan, so EGP " + amount
                        + " has been added to your credit.",
                "penalty.missingPlanRefundClient", java.util.Map.of("amount", String.valueOf(amount)));
        notificationService.notify(coach.getUser().getId(), "Missing workout plan fee",
                "An online session you ran had no workout plan, so EGP " + amount
                        + " was charged to your account and refunded to the client.",
                "penalty.missingPlanFeeCoach", java.util.Map.of("amount", String.valueOf(amount)));
    }

    /** Same, for a class place. The gym is the one left out of pocket. */
    @Override
    @Transactional
    public void chargeForUnpaidCashClass(ClassRegistration registration) {
        ClassSchedule schedule = registration.getClassSchedule();
        // The discounted amount when a promo was used — charging the list price
        // would recover more than the client ever agreed to pay.
        BigDecimal owed = ClassRegistrationServiceImpl.amountDue(registration);
        Gym gym = schedule.getGym();
        BigDecimal amount = applyCharge(registration.getClient(), owed, null, registration, null, gym,
                "Unpaid cash fee",
                "Your cash payment of EGP " + owed + " for \"" + schedule.getClassName()
                        + "\" was never received, so it has been charged to your account.",
                "penalty.unpaidCashClassClient",
                java.util.Map.of("amount", String.valueOf(owed),
                        "class", String.valueOf(schedule.getClassName())));
        if (amount == null || gym == null) return;

        notificationService.notify(gym.getManager().getId(), "Unpaid cash recovered",
                "A client did not pay cash for their class place. EGP " + amount
                        + " has been credited to your gym to cover it.",
                "penalty.unpaidCashGym", java.util.Map.of("amount", String.valueOf(amount)));
    }

    @Override
    @Transactional
    public void chargeCoachForCancellation(Booking booking) {
        CoachProfile coach = booking.getCoach();
        earningsCreditService.moveCoach(coach, COACH_CANCELLATION_PENALTY.negate());

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .client(booking.getClient())
                .payerType(PenaltyPayerType.COACH)
                .booking(booking)
                .coach(coach)
                .amount(COACH_CANCELLATION_PENALTY)
                .build());

        notificationService.notify(coach.getUser().getId(), "Session cancellation fee",
                "You cancelled a confirmed session, so a penalty fee of EGP "
                        + COACH_CANCELLATION_PENALTY + " was added to your account.",
                "penalty.coachCancellationFee", java.util.Map.of("amount", String.valueOf(COACH_CANCELLATION_PENALTY)));
    }

    @Override
    @Transactional
    public void chargeGymForClassDeactivation(ClassSchedule schedule) {
        LocalDateTime classStart = LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime());
        if (!CancellationWindow.isWithinPenaltyWindow(classStart)) return;

        Gym gym = schedule.getGym();
        earningsCreditService.moveGym(gym, GYM_CLASS_DEACTIVATION_PENALTY.negate());

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .payerType(PenaltyPayerType.GYM)
                .classSchedule(schedule)
                .gym(gym)
                .amount(GYM_CLASS_DEACTIVATION_PENALTY)
                .build());

        notificationService.notify(gym.getManager().getId(), "Class deactivation fee",
                "You deactivated \"" + schedule.getClassName() + "\" within 2 hours of its start time, "
                        + "so a penalty fee of EGP " + GYM_CLASS_DEACTIVATION_PENALTY + " was added to your account.",
                "penalty.classDeactivationFee", java.util.Map.of("class", String.valueOf(schedule.getClassName())));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasUnpaidBalance(Long clientProfileId) {
        return findClient(clientProfileId).getCreditBalance().compareTo(BigDecimal.ZERO) < 0;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean coachHasUnpaidBalance(Long coachProfileId) {
        return findCoach(coachProfileId).getCreditBalance().compareTo(BigDecimal.ZERO) < 0;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean gymHasUnpaidBalance(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId))
                .getCreditBalance().compareTo(BigDecimal.ZERO) < 0;
    }

    /**
     * Settle a coach's penalties. Mirrors the client payOff: unpaid charges flip
     * to paid and a negative balance comes back to zero, never touching credit
     * they had actually earned.
     */
    @Override
    @Transactional
    public PenaltyBalanceResponse payOffCoach(Long coachProfileId, String paymobTransactionId) {
        // Locked, not merely loaded: the new balance is computed FROM the old
        // one, so this is check-then-act and a delta cannot express it. Two
        // concurrent redemptions would otherwise each pay out the whole
        // balance. See the repository method for why it must be the first
        // touch of the row in this transaction.
        CoachProfile coach = lockCoach(coachProfileId);
        BigDecimal owed = amountOwed(coach.getCreditBalance());
        settleUnpaid(penaltyChargeRepository.findByCoachIdAndPaidFalse(coachProfileId));
        coach.setCreditBalance(coach.getCreditBalance().max(BigDecimal.ZERO));
        coachProfileRepository.save(coach);

        recordPenaltyPayment(owed, paymobTransactionId,
                PaymentPayerType.COACH, null, coach, null);
        return new PenaltyBalanceResponse(coach.getCreditBalance());
    }

    @Override
    @Transactional
    public PenaltyBalanceResponse payOffGym(Long gymId, String paymobTransactionId) {
        // Locked, not merely loaded: the new balance is computed FROM the old
        // one, so this is check-then-act and a delta cannot express it. Two
        // concurrent redemptions would otherwise each pay out the whole
        // balance. See the repository method for why it must be the first
        // touch of the row in this transaction.
        Gym gym = lockGym(gymId);
        BigDecimal owed = amountOwed(gym.getCreditBalance());
        settleUnpaid(penaltyChargeRepository.findByGymIdAndPaidFalse(gymId));
        gym.setCreditBalance(gym.getCreditBalance().max(BigDecimal.ZERO));
        gymRepository.save(gym);

        recordPenaltyPayment(owed, paymobTransactionId,
                PaymentPayerType.GYM, null, null, gym);
        return new PenaltyBalanceResponse(gym.getCreditBalance());
    }

    /** Debt is the negative part of the balance; a positive balance owes nothing. */
    private static BigDecimal amountOwed(BigDecimal balance) {
        return balance.signum() < 0 ? balance.negate() : BigDecimal.ZERO;
    }

    /**
     * Writes the settlement into the same table every other payment lands in.
     *
     * Clearing a debt used to leave no trace beyond a flipped boolean — no
     * amount, no transaction id, nothing to reconcile a card charge against.
     * Payouts are null because nobody is being paid out: this money settles a
     * balance rather than splitting between a coach and a gym.
     */
    private void recordPenaltyPayment(BigDecimal amount, String paymobTransactionId,
                                      PaymentPayerType payerType, ClientProfile client,
                                      CoachProfile coach, Gym gym) {
        if (amount.signum() <= 0) return;   // nothing was owed, nothing charged

        paymentRepository.save(Payment.builder()
                .purpose(PaymentPurpose.PENALTY)
                .payerType(payerType)
                .client(client)
                .coach(coach)
                .gym(gym)
                .amount(amount)
                .coachPayoutAmount(BigDecimal.ZERO)
                .gymPayoutAmount(null)
                .paymobTransactionId(paymobTransactionId)
                .status(PaymentStatus.COMPLETED)
                .paidAt(LocalDateTime.now())
                .build());
    }

    private void settleUnpaid(List<PenaltyCharge> unpaid) {
        LocalDateTime now = LocalDateTime.now();
        unpaid.forEach(c -> { c.setPaid(true); c.setPaidAt(now); });
        penaltyChargeRepository.saveAll(unpaid);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyChargeResponse> listForClient(Long clientProfileId) {
        return penaltyChargeRepository.findByClientId(clientProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyChargeResponse> listForGym(Long gymId) {
        return penaltyChargeRepository.findByGymIdAsPayer(gymId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyChargeResponse> listForCoach(Long coachProfileId) {
        return penaltyChargeRepository.findByCoachIdAsPayer(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyChargeResponse> listCompensationForCoach(Long coachProfileId) {
        return penaltyChargeRepository.findByCoachIdAsBeneficiary(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PenaltyChargeResponse> listCompensationForGym(Long gymId) {
        return penaltyChargeRepository.findByGymIdAsBeneficiary(gymId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PenaltyBalanceResponse getGymBalance(Long gymId) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        return new PenaltyBalanceResponse(gym.getCreditBalance());
    }

    /** Simulated payment — flips unpaid charges to paid and brings a negative
     *  credit balance back up to zero (never touches an already-positive balance). */
    @Override
    @Transactional
    public PenaltyBalanceResponse payOff(Long clientProfileId, String paymobTransactionId) {
        // Locked, not merely loaded: the new balance is computed FROM the old
        // one, so this is check-then-act and a delta cannot express it. Two
        // concurrent redemptions would otherwise each pay out the whole
        // balance. See the repository method for why it must be the first
        // touch of the row in this transaction.
        ClientProfile client = lockClient(clientProfileId);
        BigDecimal owed = amountOwed(client.getCreditBalance());
        settleUnpaid(penaltyChargeRepository.findByClientIdAndPaidFalse(clientProfileId));

        client.setCreditBalance(client.getCreditBalance().max(BigDecimal.ZERO));
        clientProfileRepository.save(client);

        recordPenaltyPayment(owed, paymobTransactionId,
                PaymentPayerType.CLIENT, client, null, null);
        return new PenaltyBalanceResponse(client.getCreditBalance());
    }

    @Override
    @Transactional(readOnly = true)
    public PenaltyBalanceResponse getCoachBalance(Long coachProfileId) {
        return new PenaltyBalanceResponse(findCoach(coachProfileId).getCreditBalance());
    }

    /** Simulated cash-out — the mirror of payOff: where payOff clears what is
     *  owed, this pays out what is owned and leaves the balance at zero. */
    @Override
    @Transactional
    public PenaltyBalanceResponse redeemCoachCredit(Long coachProfileId) {
        // Locked, not merely loaded: the new balance is computed FROM the old
        // one, so this is check-then-act and a delta cannot express it. Two
        // concurrent redemptions would otherwise each pay out the whole
        // balance. See the repository method for why it must be the first
        // touch of the row in this transaction.
        CoachProfile coach = lockCoach(coachProfileId);
        BigDecimal redeemed = requireRedeemable(coach.getCreditBalance());

        coach.setCreditBalance(BigDecimal.ZERO);
        coachProfileRepository.save(coach);

        notificationService.notify(coach.getUser().getId(), "Credit redeemed",
                "EGP " + redeemed + " has been paid out from your FitLink credit balance.",
                "credit.redeemed", java.util.Map.of("amount", String.valueOf(redeemed)));
        return new PenaltyBalanceResponse(coach.getCreditBalance());
    }

    @Override
    @Transactional
    public PenaltyBalanceResponse redeemGymCredit(Long gymId) {
        // Locked, not merely loaded: the new balance is computed FROM the old
        // one, so this is check-then-act and a delta cannot express it. Two
        // concurrent redemptions would otherwise each pay out the whole
        // balance. See the repository method for why it must be the first
        // touch of the row in this transaction.
        Gym gym = lockGym(gymId);
        BigDecimal redeemed = requireRedeemable(gym.getCreditBalance());

        gym.setCreditBalance(BigDecimal.ZERO);
        gymRepository.save(gym);

        notificationService.notify(gym.getManager().getId(), "Credit redeemed",
                "EGP " + redeemed + " has been paid out from your FitLink credit balance.",
                "credit.redeemed", java.util.Map.of("amount", String.valueOf(redeemed)));
        return new PenaltyBalanceResponse(gym.getCreditBalance());
    }

    /**
     * The client counterpart of redeemCoachCredit.
     *
     * Same rule, one difference worth stating: a client's positive credit is
     * already spendable at checkout, so this is a cash-out of money they could
     * otherwise have put toward a booking, not their only route to using it.
     * A negative balance is a penalty debt and is settled through payOff, which
     * is why only a strictly positive one is redeemable here.
     */
    @Override
    @Transactional
    public PenaltyBalanceResponse redeemClientCredit(Long clientProfileId) {
        // Locked, not merely loaded: the new balance is computed FROM the old
        // one, so this is check-then-act and a delta cannot express it. Two
        // concurrent redemptions would otherwise each pay out the whole
        // balance. See the repository method for why it must be the first
        // touch of the row in this transaction.
        ClientProfile client = lockClient(clientProfileId);
        BigDecimal redeemed = requireRedeemable(client.getCreditBalance());

        client.setCreditBalance(BigDecimal.ZERO);
        clientProfileRepository.save(client);

        notificationService.notify(client.getUser().getId(), "Credit redeemed",
                "EGP " + redeemed + " has been paid out from your FitLink credit balance.",
                "credit.redeemed", java.util.Map.of("amount", String.valueOf(redeemed)));
        return new PenaltyBalanceResponse(client.getCreditBalance());
    }

    /** Only a strictly positive balance is redeemable — a zero or negative one
     *  means there is nothing owned to pay out. */
    private BigDecimal requireRedeemable(BigDecimal balance) {
        if (balance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConflictException("There is no credit available to redeem.");
        }
        return balance;
    }

    // ── locked lookups, for the six methods whose new balance depends on the old ──

    private CoachProfile lockCoach(Long coachProfileId) {
        return coachProfileRepository.findByIdForUpdate(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
    }

    private Gym lockGym(Long gymId) {
        return gymRepository.findByIdForUpdate(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private ClientProfile lockClient(Long clientProfileId) {
        return clientProfileRepository.findByIdForUpdate(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
    }

    private CoachProfile findCoach(Long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
    }

    private ClientProfile findClient(Long clientProfileId) {
        return clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
    }

    private PenaltyChargeResponse toResponse(PenaltyCharge c) {
        return new PenaltyChargeResponse(
                c.getId(),
                c.getBooking() != null ? c.getBooking().getId() : null,
                c.getClassRegistration() != null ? c.getClassRegistration().getId() : null,
                c.getClassSchedule() != null ? c.getClassSchedule().getId() : null,
                c.getClassSchedule() != null ? c.getClassSchedule().getClassName() : null,
                c.getCoach() != null ? c.getCoach().getUser().getFullName() : null,
                c.getGym() != null ? c.getGym().getBusinessName() : null,
                c.getPayerType().name(),
                c.getAmount(),
                c.getReversedAmount(),
                c.getPaid(),
                c.getCreatedAt(),
                c.getPaidAt()
        );
    }
}
