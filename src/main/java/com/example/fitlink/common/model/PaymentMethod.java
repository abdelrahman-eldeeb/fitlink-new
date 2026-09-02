package com.example.fitlink.common.model;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;

/** How a package or membership was paid for. VISA is the simulated Paymob
 *  online charge; CASH is settled in person, so the coach or gym needs to know
 *  they are still owed the money. */
public enum PaymentMethod {
    VISA,
    CASH;

    /** Parses the wire value, defaulting to VISA when absent so a client that
     *  omits the field keeps working. Rejects anything else rather than
     *  silently recording the wrong method. */
    public static PaymentMethod from(String raw) {
        if (raw == null || raw.isBlank()) return VISA;
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown payment method: " + raw);
        }
    }
}
