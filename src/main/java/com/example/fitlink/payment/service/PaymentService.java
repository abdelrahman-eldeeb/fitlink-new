package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.payment.dto.PaymentDtos.InitiatePaymentRequest;
import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;

public interface PaymentService {

    /** US-06 — charges via Paymob, automatically splitting off the platform commission. */
    PaymentResponse pay(InitiatePaymentRequest request);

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

    /** Takes a recorded session payment back out of the reports when the client
     *  is actually refunded. Revenue queries only count COMPLETED. */
    void refundSessionPayment(Booking booking);
}
