package com.example.fitlink.penalty.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyBalanceResponse;
import com.example.fitlink.penalty.dto.PenaltyDtos.PenaltyChargeResponse;
import com.example.fitlink.schedule.model.ClassRegistration;

import java.util.List;

public interface PenaltyService {

    /** US-22a — no-op unless the booking is being cancelled within the penalty window. */
    void chargeForLateBookingCancellation(Booking booking);

    /** US-22a — same for a gym class registration. */
    void chargeForLateClassCancellation(ClassRegistration registration);

    /** US-22b — used by BookingService/ClassRegistrationService to block new bookings.
     *  True when the client's credit_balance has gone negative. */
    boolean hasUnpaidBalance(Long clientProfileId);

    List<PenaltyChargeResponse> listForClient(Long clientProfileId);

    /** Simulated payment, same convention as every other "pay" flow in this app. */
    PenaltyBalanceResponse payOff(Long clientProfileId);
}
