package com.example.fitlink.payment.service;

import java.math.BigDecimal;

/**
 * One outstanding cash payment, shaped the same whether it is a session or a
 * class so the coach and gym screens can render one list.
 *
 * `id` is the booking id for SESSION and the class-registration id for CLASS —
 * the confirm/reject endpoints are separate per type, so there is no ambiguity.
 */
public record PendingCashPaymentResponse(
        String type,          // "SESSION" | "CLASS"
        Long id,
        String clientName,
        String title,
        String date,          // ISO date
        String startTime,
        BigDecimal amountEgp,
        String paymentConfirmationStatus
) {}
