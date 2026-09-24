package com.example.fitlink.common.model;

/** Whether the money for a package or membership purchase has actually landed.
 *  A VISA purchase is CONFIRMED on creation (the simulated Paymob charge
 *  settles immediately). A CASH purchase starts PENDING and only becomes
 *  usable once the coach — or the gym, for a gym-affiliated coach — confirms
 *  they were paid in person. REJECTED is terminal: the purchase never counted. NOT_APPLICABLE is an
 *  external booking, which FitLink never charged. */
public enum PaymentConfirmationStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    /** An external booking (phase_bq): the coach or gym took the client
     *  directly, and whatever they were paid never went through FitLink. No
     *  money path acts on it — each one keys off PENDING or CONFIRMED. Only
     *  ever on a booking or class place whose source is EXTERNAL. */
    NOT_APPLICABLE
}
