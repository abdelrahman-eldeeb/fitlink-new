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

    /** US-22b — used by BookingService/ClassRegistrationService to block new bookings.
     *  True when the client's credit_balance has gone negative. */
    boolean hasUnpaidBalance(Long clientProfileId);

    List<PenaltyChargeResponse> listForClient(Long clientProfileId);

    /** US-62b — a gym's own class-deactivation penalty history. */
    List<PenaltyChargeResponse> listForGym(Long gymId);

    /** US-58a — a coach's own cancellation-penalty history. */
    List<PenaltyChargeResponse> listForCoach(Long coachProfileId);

    /** US-62b — a gym's current penalty balance (negative = amount owed). */
    PenaltyBalanceResponse getGymBalance(Long gymId);

    /** Simulated payment, same convention as every other "pay" flow in this app. */
    PenaltyBalanceResponse payOff(Long clientProfileId);
}
