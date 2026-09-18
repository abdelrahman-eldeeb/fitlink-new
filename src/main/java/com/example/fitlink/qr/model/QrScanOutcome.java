package com.example.fitlink.qr.model;

/**
 * Every way a verification can end. Recorded on every attempt, including the
 * ones where the token resolved to nothing — the failures are the half that
 * shows an attack in progress.
 *
 * <p>These are internal names. What a scanner is told is a much coarser thing
 * (see QrDtos.VerifyResponse): distinguishing "this token never existed" from
 * "this token exists but is not yours" hands an attacker a membership oracle
 * for free.
 */
public enum QrScanOutcome {
    VALID,
    EXPIRED,
    ALREADY_USED,
    REVOKED,
    /** Failed the signature check, or hashed to nothing we hold. */
    INVALID,
    /** Real and live, presented by somebody with no business consuming it. */
    NOT_AUTHORIZED,
    RATE_LIMITED,
    /** Real, live and presented by the right desk, but the client holding it
     *  owes FitLink money (ClientDebtGuard), so nothing they hold is used until
     *  it is paid. Checked last, once the scanner is known to be a party — the
     *  only people told a client is in debt are the coach or gym in front of
     *  them. The code is left live. */
    CLIENT_IN_DEBT
}
