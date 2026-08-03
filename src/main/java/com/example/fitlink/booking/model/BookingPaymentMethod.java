package com.example.fitlink.booking.model;

/** How a session was funded, recorded so a cancellation refunds the right way.
 *
 *  VISA money came in online and goes back to My Credit; CASH was never
 *  collected, so there is nothing to return. CREDIT came out of My Credit and
 *  goes back there. PACKAGE and MEMBERSHIP need no refund at all — the
 *  reserved session frees itself once the booking stops counting as CONFIRMED. */
public enum BookingPaymentMethod {
    VISA,
    CASH,
    CREDIT,
    PACKAGE,
    MEMBERSHIP;

    /** True when cancelling should put money back into My Credit. */
    public boolean refundsToCredit() {
        return this == VISA || this == CREDIT;
    }
}
