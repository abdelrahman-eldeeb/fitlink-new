package com.example.fitlink.schedule.model;

/** How a class registration was paid for. VISA and TOKENS differ only in where
 *  the money came from; MEMBERSHIP means none came in here at all — it was taken
 *  when the client bought a tier that covers the gym's classes, so these
 *  registrations are deliberately skipped by class revenue.
 *
 *  CASH is historical (cash was removed, owner brief 2026-09-25): old rows keep
 *  it, nothing new is written with it. */
public enum ClassPaymentMethod {
    VISA,
    TOKENS,
    /** Historical rows only. */
    CASH,
    MEMBERSHIP
}
