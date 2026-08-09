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
import com.example.fitlink.penalty.repository.PenaltyChargeRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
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
                        + "EGP " + compensation + " has been credited to your account to compensate you.");
    }

    @Override
    @Transactional
    public void chargeForLateClassCancellation(ClassRegistration registration) {
        ClassSchedule schedule = registration.getClassSchedule();
        LocalDateTime classStart = LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime());
        if (!CancellationWindow.isWithinPenaltyWindow(classStart)) return;

        BigDecimal price = schedule.getPriceEgp() != null ? schedule.getPriceEgp() : BigDecimal.ZERO;
        Gym gym = schedule.getGym();
        BigDecimal compensation = charge(registration.getClient(), price, null, registration, null, gym);
        if (compensation == null) return;

        notificationService.notify(gym.getManager().getId(), "Late cancellation",
                "A client cancelled a class registration within 2 hours of the start time. "
                        + "EGP " + compensation + " has been credited to your gym to compensate you.");
    }

    /** Returns the fee charged (and credited to the counterparty), or null when
     *  the booking/class was free and there was nothing to charge. */
    private BigDecimal charge(ClientProfile client, BigDecimal price, Booking booking,
                              ClassRegistration registration, CoachProfile coach, Gym gym) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) return null;
        return applyCharge(client, price.multiply(PENALTY_RATE), booking, registration, coach, gym,
                "Late cancellation fee",
                "You cancelled within 2 hours of the start time, so a penalty fee of EGP "
                        + price.multiply(PENALTY_RATE) + " was added to your account.");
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
                                   String notificationTitle, String notificationBody) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return null;
        client.setCreditBalance(client.getCreditBalance().subtract(amount));
        clientProfileRepository.save(client);

        // The fee exists to compensate whoever lost the slot, so the same amount
        // moves across to them — a coach for a booking, the gym for a class.
        // Without this the charge was only ever a debit and the "to compensate
        // you" notification was not backed by any actual credit.
        if (coach != null) {
            coach.setCreditBalance(coach.getCreditBalance().add(amount));
            coachProfileRepository.save(coach);
        }
        if (gym != null) {
            gym.setCreditBalance(gym.getCreditBalance().add(amount));
            gymRepository.save(gym);
        }

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .client(client)
                .payerType(PenaltyPayerType.CLIENT)
                .booking(booking)
                .classRegistration(registration)
                .coach(coach)
                .gym(gym)
                .amount(amount)
                .build());

        notificationService.notify(client.getUser().getId(), notificationTitle, notificationBody);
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
                        + " was never received, so it has been charged to your account.");
        if (amount == null || coach == null) return;

        notificationService.notify(coach.getUser().getId(), "Unpaid cash recovered",
                "A client did not pay cash for their session. EGP " + amount
                        + " has been credited to your account to cover it.");
    }

    /** Same, for a class place. The gym is the one left out of pocket. */
    @Override
    @Transactional
    public void chargeForUnpaidCashClass(ClassRegistration registration) {
        ClassSchedule schedule = registration.getClassSchedule();
        BigDecimal owed = schedule.getPriceEgp();
        Gym gym = schedule.getGym();
        BigDecimal amount = applyCharge(registration.getClient(), owed, null, registration, null, gym,
                "Unpaid cash fee",
                "Your cash payment of EGP " + owed + " for \"" + schedule.getClassName()
                        + "\" was never received, so it has been charged to your account.");
        if (amount == null || gym == null) return;

        notificationService.notify(gym.getManager().getId(), "Unpaid cash recovered",
                "A client did not pay cash for their class place. EGP " + amount
                        + " has been credited to your gym to cover it.");
    }

    @Override
    @Transactional
    public void chargeCoachForCancellation(Booking booking) {
        CoachProfile coach = booking.getCoach();
        coach.setCreditBalance(coach.getCreditBalance().subtract(COACH_CANCELLATION_PENALTY));
        coachProfileRepository.save(coach);

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .client(booking.getClient())
                .payerType(PenaltyPayerType.COACH)
                .booking(booking)
                .coach(coach)
                .amount(COACH_CANCELLATION_PENALTY)
                .build());

        notificationService.notify(coach.getUser().getId(), "Session cancellation fee",
                "You cancelled a confirmed session, so a penalty fee of EGP "
                        + COACH_CANCELLATION_PENALTY + " was added to your account.");
    }

    @Override
    @Transactional
    public void chargeGymForClassDeactivation(ClassSchedule schedule) {
        LocalDateTime classStart = LocalDateTime.of(schedule.getClassDate(), schedule.getStartTime());
        if (!CancellationWindow.isWithinPenaltyWindow(classStart)) return;

        Gym gym = schedule.getGym();
        gym.setCreditBalance(gym.getCreditBalance().subtract(GYM_CLASS_DEACTIVATION_PENALTY));
        gymRepository.save(gym);

        penaltyChargeRepository.save(PenaltyCharge.builder()
                .payerType(PenaltyPayerType.GYM)
                .classSchedule(schedule)
                .gym(gym)
                .amount(GYM_CLASS_DEACTIVATION_PENALTY)
                .build());

        notificationService.notify(gym.getManager().getId(), "Class deactivation fee",
                "You deactivated \"" + schedule.getClassName() + "\" within 2 hours of its start time, "
                        + "so a penalty fee of EGP " + GYM_CLASS_DEACTIVATION_PENALTY + " was added to your account.");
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
    public PenaltyBalanceResponse payOffCoach(Long coachProfileId) {
        CoachProfile coach = findCoach(coachProfileId);
        settleUnpaid(penaltyChargeRepository.findByCoachIdAndPaidFalse(coachProfileId));
        coach.setCreditBalance(coach.getCreditBalance().max(BigDecimal.ZERO));
        coachProfileRepository.save(coach);
        return new PenaltyBalanceResponse(coach.getCreditBalance());
    }

    @Override
    @Transactional
    public PenaltyBalanceResponse payOffGym(Long gymId) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        settleUnpaid(penaltyChargeRepository.findByGymIdAndPaidFalse(gymId));
        gym.setCreditBalance(gym.getCreditBalance().max(BigDecimal.ZERO));
        gymRepository.save(gym);
        return new PenaltyBalanceResponse(gym.getCreditBalance());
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
    public PenaltyBalanceResponse payOff(Long clientProfileId) {
        ClientProfile client = findClient(clientProfileId);
        List<PenaltyCharge> unpaid = penaltyChargeRepository.findByClientIdAndPaidFalse(clientProfileId);
        LocalDateTime now = LocalDateTime.now();
        unpaid.forEach(c -> { c.setPaid(true); c.setPaidAt(now); });
        penaltyChargeRepository.saveAll(unpaid);

        client.setCreditBalance(client.getCreditBalance().max(BigDecimal.ZERO));
        clientProfileRepository.save(client);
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
        CoachProfile coach = findCoach(coachProfileId);
        BigDecimal redeemed = requireRedeemable(coach.getCreditBalance());

        coach.setCreditBalance(BigDecimal.ZERO);
        coachProfileRepository.save(coach);

        notificationService.notify(coach.getUser().getId(), "Credit redeemed",
                "EGP " + redeemed + " has been paid out from your FitLink credit balance.");
        return new PenaltyBalanceResponse(coach.getCreditBalance());
    }

    @Override
    @Transactional
    public PenaltyBalanceResponse redeemGymCredit(Long gymId) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
        BigDecimal redeemed = requireRedeemable(gym.getCreditBalance());

        gym.setCreditBalance(BigDecimal.ZERO);
        gymRepository.save(gym);

        notificationService.notify(gym.getManager().getId(), "Credit redeemed",
                "EGP " + redeemed + " has been paid out from your FitLink credit balance.");
        return new PenaltyBalanceResponse(gym.getCreditBalance());
    }

    /** Only a strictly positive balance is redeemable — a zero or negative one
     *  means there is nothing owned to pay out. */
    private BigDecimal requireRedeemable(BigDecimal balance) {
        if (balance.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConflictException("There is no credit available to redeem.");
        }
        return balance;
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
