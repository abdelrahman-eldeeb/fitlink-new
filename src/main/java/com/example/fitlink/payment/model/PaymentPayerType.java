package com.example.fitlink.payment.model;

/** Who a payment came from. Bookings are always paid by a client; a penalty
 *  balance can be owed — and settled — by any of the three. */
public enum PaymentPayerType {
    CLIENT,
    COACH,
    GYM
}
