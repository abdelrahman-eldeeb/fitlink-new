package com.example.fitlink.payment.model;

/** What a payment was for. Kept explicit rather than inferred from which
 *  columns are populated, so a query can filter on intent directly. */
public enum PaymentPurpose {
    BOOKING,
    PENALTY,
    /** A package purchase, split between coach and gym on the same agreed
     *  percentage a booking uses. */
    PACKAGE,
    /** A place in a gym class. Split on the same percentage, but the other way
     *  round: the class is the gym's, so the coach receives their share rather
     *  than keeping the remainder. */
    CLASS
}
