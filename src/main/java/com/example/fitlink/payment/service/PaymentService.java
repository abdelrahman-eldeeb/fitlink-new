package com.example.fitlink.payment.service;

import com.example.fitlink.payment.dto.PaymentDtos.InitiatePaymentRequest;
import com.example.fitlink.payment.dto.PaymentDtos.PaymentResponse;

public interface PaymentService {

    /** US-06 — charges via Paymob, automatically splitting off the platform commission. */
    PaymentResponse pay(InitiatePaymentRequest request);

    PaymentResponse getByBookingId(Long bookingId);
}
