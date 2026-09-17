package com.example.fitlink.qr.service;

/**
 * What the QR image actually says: {@code FITLINK:REDEEM:v1:<token>}.
 *
 * <p>Not a URL, on purpose. Until 2026-09-16 the image encoded
 * {@code <frontend>/qr/<token>}, which meant any phone camera — the iPhone
 * Camera app, Google Lens, a third-party scanner — offered to open it, and the
 * page it opened redeemed the code in whatever browser happened to hold a coach
 * or gym sign-in. That is a second redemption path outside the app, and it is
 * gone. An external camera now sees a line of text and nothing to tap.
 *
 * <p>This is <b>not</b> the security boundary and nothing should treat it as
 * one. The prefix is public and trivially reproduced; what refuses a copied
 * token is still the server — authentication, the scanner's claim on the
 * transaction, expiry and single use. The format exists so that no
 * off-the-shelf reader turns the code into an action, and so the in-app
 * scanner can tell a FitLink code from a menu QR without a round trip.
 *
 * <p>{@code v1} is the payload's version, independent of the token's own
 * {@code v1.} prefix: the envelope and the credential can change separately.
 */
public final class QrPayload {

    public static final String PREFIX = "FITLINK:REDEEM:v1:";

    /** Longer than any token we mint (about 70 characters) with room to spare,
     *  and short enough that a pasted novel is refused before it is hashed. */
    private static final int MAX_LENGTH = 256;

    private QrPayload() {}

    /** The text drawn into the image. */
    public static String of(String rawToken) {
        return PREFIX + rawToken;
    }

    /**
     * The token inside a scanned payload, or {@code null} if this is not a
     * FitLink redemption code.
     *
     * <p>A bare token is refused as well. Nothing legitimate sends one: the
     * in-app scanner forwards what the camera read, and the camera reads the
     * payload. Accepting both would keep the old URL-era shape alive as a way
     * in for no benefit.
     */
    public static String tokenFrom(String scanned) {
        if (scanned == null || scanned.length() > MAX_LENGTH) return null;
        String trimmed = scanned.strip();
        if (!trimmed.startsWith(PREFIX)) return null;
        String token = trimmed.substring(PREFIX.length());
        return token.isEmpty() ? null : token;
    }
}
