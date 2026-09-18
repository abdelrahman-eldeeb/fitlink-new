package com.example.fitlink.common.exception;

import java.math.BigDecimal;

/**
 * A client who owes money tried to book, buy or use something (owner rule
 * 2026-09-18, round 2). Still a 409, but answered with the error code
 * {@code OUTSTANDING_DEBT} rather than {@code CONFLICT}, so the app can tell
 * this refusal apart from every other conflict and show its own translated
 * explanation with a way to pay — the English message is only the fallback.
 *
 * <p>Thrown by ClientDebtGuard and nowhere else.
 */
public class OutstandingDebtException extends ConflictException {

    public static final String CODE = "OUTSTANDING_DEBT";

    public OutstandingDebtException(BigDecimal owed) {
        super("You owe FitLink EGP " + owed + " from an unpaid cash payment or a late-cancellation fee. "
                + "Pay it off on My Credit before you book, buy or use anything else.");
    }
}
