package com.example.fitlink.booking.model;

/**
 * Who a booking — a session booking or a class place — is for (phase_bq).
 *
 * <p>FITLINK: a FitLink client, with everything that comes with that — the
 * payment, the QR code, package or membership use, points, notifications and
 * the client's own cancellation rules.
 *
 * <p>EXTERNAL: someone the coach or gym booked directly, outside FitLink, known
 * only by a name and a phone number. It holds one place and nothing else: no
 * account, no payment ({@code NOT_APPLICABLE}), no QR, no package, membership,
 * credit or points, no messages. Its coach or gym cancels it at any time and
 * nothing moves. Both kinds live in the same table and take seats from the same
 * count, so there is one answer to "how full is this".
 */
public enum BookingSource {
    FITLINK,
    EXTERNAL;

    /** The API's {@code clientType}: a FitLink client or an external one. The
     *  same thing as the source, named for the reader of a roster. */
    public String clientType() {
        return name();
    }
}
