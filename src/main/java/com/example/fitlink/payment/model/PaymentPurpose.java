package com.example.fitlink.payment.model;

/** What a payment was for. Kept explicit rather than inferred from which
 *  columns are populated, so a query can filter on intent directly. */
public enum PaymentPurpose {
    BOOKING,
    PENALTY
}
