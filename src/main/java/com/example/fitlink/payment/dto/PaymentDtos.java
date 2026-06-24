package com.example.fitlink.payment.dto;

import java.math.BigDecimal;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** US-06 — client triggers payment for an already-confirmed booking. */
    public record InitiatePaymentRequest(
            Long bookingId,
            String paymobTransactionId
    ) {
    }

    public record PaymentResponse(
            Long id,
            Long bookingId,
            BigDecimal amount,
            BigDecimal gymPayoutAmount,
            BigDecimal coachPayoutAmount,
            String status
    ) {
    }
}
