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
        /** When it ends — the unpaid window opens here and closes an hour later,
         *  so the UI can offer the action only while it would actually work. */
        String endTime,
        BigDecimal amountEgp,
        String paymentConfirmationStatus
) {}
