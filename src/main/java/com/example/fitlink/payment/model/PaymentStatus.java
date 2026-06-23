package com.example.fitlink.payment.model;

/** Lifecycle status of a Paymob transaction (US-06). */
public enum PaymentStatus {
    PENDING,
    COMPLETED,
    FAILED,
    REFUNDED
}
