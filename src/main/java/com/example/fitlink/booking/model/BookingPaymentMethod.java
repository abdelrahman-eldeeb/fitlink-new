package com.example.fitlink.booking.model;

/** How a session was funded, recorded so a cancellation refunds the right way.
 *
 *  VISA money came in online and goes back to My Credit; TOKENS came out of
 *  the client's Token wallet and goes back there (phase_bu — ClientRefunds
 *  decides which from the Token ledger). PACKAGE and MEMBERSHIP need no refund
 *  at all — the reserved session frees itself once the booking stops counting
 *  as CONFIRMED.
 *
 *  CASH and CREDIT are historical: cash was removed and My Credit is no longer
 *  a way to pay (owner brief 2026-09-25). Old rows still carry them, so they
 *  stay readable; nothing new is written with either. */
public enum BookingPaymentMethod {
    VISA,
    TOKENS,
    /** Historical rows only. */
    CASH,
    /** Historical rows only. */
    CREDIT,
    PACKAGE,
    MEMBERSHIP;

    /** True when cancelling should give money back to the client. */
    public boolean refundsMoney() {
        return this == VISA || this == TOKENS || this == CREDIT;
    }
}
