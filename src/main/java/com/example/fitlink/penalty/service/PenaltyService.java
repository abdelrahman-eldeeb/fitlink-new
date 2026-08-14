package com.example.fitlink.penalty.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyBalanceResponse;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyChargeResponse;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;

import java.util.List;

public interface PenaltyService {

    /** US-22a — no-op unless the booking is being cancelled within the penalty window. */
    void chargeForLateBookingCancellation(Booking booking);

    /** US-22a — same for a gym class registration. */
    void chargeForLateClassCancellation(ClassRegistration registration);

    /** US-58a — flat fee debited from the coach, regardless of timing,
     *  whenever the coach cancels a confirmed session (not the client). */
    void chargeCoachForCancellation(Booking booking);

    /** US-62b — flat fee debited from the gym, only when the class is
     *  deactivated within 2 hours of its start time. */
    void chargeGymForClassDeactivation(ClassSchedule schedule);

    /** Client never handed over the cash they promised for a session — charged
     *  the full unpaid amount, not a percentage of it. */
    void chargeForUnpaidCashSession(Booking booking);

    /** Same, for a class place taken on cash that never arrived. */
    void chargeForUnpaidCashClass(ClassRegistration registration);

    /** An online session delivered without the workout plan the client was owed.
     *  No-op for in-person sessions and for sessions that did get a plan. */
    void chargeCoachForMissingOnlinePlan(Booking booking);

    /** US-22b — used by BookingService/ClassRegistrationService to block new bookings.
     *  True when the client's credit_balance has gone negative. */
    boolean hasUnpaidBalance(Long clientProfileId);

    /** A negative balance is debt. Coaches and gyms are held to the same rule as
     *  clients: owe money, and your actions on the platform stop until you pay. */
    boolean coachHasUnpaidBalance(Long coachProfileId);

    boolean gymHasUnpaidBalance(Long gymId);

    List<PenaltyChargeResponse> listForClient(Long clientProfileId);

    /** US-62b — a gym's own class-deactivation penalty history. */
    List<PenaltyChargeResponse> listForGym(Long gymId);

    /** US-58a — a coach's own cancellation-penalty history. */
    List<PenaltyChargeResponse> listForCoach(Long coachProfileId);

    /** Late-cancellation fees this coach was compensated with (money in, not owed). */
    List<PenaltyChargeResponse> listCompensationForCoach(Long coachProfileId);

    /** Late-cancellation fees this gym was compensated with. */
    List<PenaltyChargeResponse> listCompensationForGym(Long gymId);

    /** US-62b — a gym's current penalty balance (negative = amount owed). */
    PenaltyBalanceResponse getGymBalance(Long gymId);

    /** Simulated payment, same convention as every other "pay" flow in this app. */
    PenaltyBalanceResponse payOff(Long clientProfileId, String paymobTransactionId);

    /** Settle a coach's own penalties — the mirror of payOff for a coach. Without
     *  this a coach blocked for debt would have no way back. */
    PenaltyBalanceResponse payOffCoach(Long coachProfileId, String paymobTransactionId);

    PenaltyBalanceResponse payOffGym(Long gymId, String paymobTransactionId);

    /** A coach's current penalty balance (negative = amount owed). */
    PenaltyBalanceResponse getCoachBalance(Long coachProfileId);

    /** Simulated cash-out — pays a positive credit balance out to the coach and
     *  resets it to zero. Rejected when there is nothing to redeem. */
    PenaltyBalanceResponse redeemCoachCredit(Long coachProfileId);

    /** Simulated cash-out of a gym's positive credit balance. */
    PenaltyBalanceResponse redeemGymCredit(Long gymId);

    /** The client counterpart. Their credit is also spendable at checkout, so
     *  redeeming is a choice between taking the money out and keeping it for a
     *  booking — not the only way to get value from it, as it is for the
     *  other two. */
    PenaltyBalanceResponse redeemClientCredit(Long clientProfileId);
}
