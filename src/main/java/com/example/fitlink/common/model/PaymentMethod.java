package com.example.fitlink.common.model;

import com.example.fitlink.common.exception.BadRequestException;

/**
 * How a client pays (owner brief 2026-09-25, phase_bu): by card (VISA, the
 * simulated Paymob charge) or with FitLink Tokens. Nothing else.
 *
 * <p>CASH is kept only so rows written before cash was removed still load; it
 * is never accepted for anything new — {@link #from} refuses it, and so does
 * every purchase path that reads a method.
 */
public enum PaymentMethod {
    VISA,
    TOKENS,
    /** Historical rows only. Refused for anything new. */
    CASH;

    /** Parses the wire value, defaulting to VISA when absent so a client that
     *  omits the field keeps working. Refuses cash, and anything unknown,
     *  rather than silently recording the wrong method. */
    public static PaymentMethod from(String raw) {
        if (raw == null || raw.isBlank()) return VISA;
        PaymentMethod method;
        try {
            method = valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown payment method: " + raw);
        }
        if (method == CASH) throw cashRefused();
        return method;
    }

    public static BadRequestException cashRefused() {
        return new BadRequestException(
                "Cash is no longer accepted. Pay by card or with FitLink Tokens.");
    }
}
