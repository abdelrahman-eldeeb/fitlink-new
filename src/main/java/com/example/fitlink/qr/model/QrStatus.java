package com.example.fitlink.qr.model;

/**
 * The states a credential is *stored* in. EXPIRED is deliberately absent: it is
 * a fact about the clock, not a stored value, so it is derived at read time from
 * {@code expiresAt}. Storing it would mean a credential is only expired once
 * some sweeper has got round to saying so — and a window where a stale ACTIVE
 * row is still honoured is exactly the window an attacker wants.
 */
public enum QrStatus { ACTIVE, USED, REVOKED }
