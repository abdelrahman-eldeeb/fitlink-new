package com.example.fitlink.common.model;

/** Whether the money for a package or membership purchase has actually landed.
 *  A VISA purchase is CONFIRMED on creation (the simulated Paymob charge
 *  settles immediately). A CASH purchase starts PENDING and only becomes
 *  usable once the coach — or the gym, for a gym-affiliated coach — confirms
 *  they were paid in person. REJECTED is terminal: the purchase never counted. */
public enum PaymentConfirmationStatus {
    PENDING,
    CONFIRMED,
    REJECTED
}
