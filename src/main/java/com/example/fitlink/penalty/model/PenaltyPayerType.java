package com.example.fitlink.penalty.model;

/** US-58a — who the penalty amount is actually debited from. Historically
 *  every PenaltyCharge was client-paid; coach/gym-initiated cancellations
 *  (US-58a/US-62b) now debit the provider instead. */
public enum PenaltyPayerType {
    CLIENT,
    COACH,
    GYM
}
