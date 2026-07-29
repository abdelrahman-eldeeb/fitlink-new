package com.example.fitlink.waitlist.model;

/** US-43a/US-43b — lifecycle of one client's waitlist entry.
 *  WAITING: joined, no opening yet.
 *  OFFERED: a cancellation freed the slot/spot; this client has 30 minutes
 *           to confirm before the offer lapses. Every WAITING entry for the
 *           same target is offered at once — first to confirm wins.
 *  CONFIRMED: this client claimed the spot; a real booking/registration exists.
 *  EXPIRED: the 30-minute window passed, or someone else claimed it first.
 *  CANCELLED: the client left the waitlist voluntarily. */
public enum WaitlistStatus {
    WAITING,
    OFFERED,
    CONFIRMED,
    EXPIRED,
    CANCELLED
}
