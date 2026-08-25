package com.example.fitlink.qr.model;

/**
 * What a successful scan actually does — which is all the credential needs to
 * know about how the client paid.
 *
 * <p>Named for the effect rather than mirroring VISA/CASH/CREDIT so the two
 * cannot drift apart when a new way to pay is added: whatever it is called, it
 * either arrives before the service or at it.
 */
public enum QrSettlementMode {
    /** Card or credit. The money was collected up front and is sitting in the
     *  platform's holding account; scanning moves it to whoever earned it. */
    RELEASE_HELD,
    /** Cash. Nothing has been collected and no payment exists yet; scanning is
     *  the provider saying the notes are in their hand, which is what records
     *  the payment and credits them. */
    CONFIRM_CASH
}
