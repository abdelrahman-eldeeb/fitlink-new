package com.example.fitlink.schedule.model;

/** How a class registration was paid for. VISA and CASH differ only in where
 *  the money came in; MEMBERSHIP means none came in here at all — it was taken
 *  when the client bought a tier that covers the gym's classes, so these
 *  registrations are deliberately skipped by class revenue. */
public enum ClassPaymentMethod {
    VISA,
    CASH,
    MEMBERSHIP
}
