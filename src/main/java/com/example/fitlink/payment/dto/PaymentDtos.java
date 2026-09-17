package com.example.fitlink.payment.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** US-06 — client triggers payment for an already-confirmed booking.
     *  promoCode is optional (US-17). */
    public record InitiatePaymentRequest(
            @NotNull(message = "A booking is required.") Long bookingId,
            String paymobTransactionId,
            String promoCode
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
