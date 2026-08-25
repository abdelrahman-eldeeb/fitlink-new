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
    RATE_LIMITED
}
