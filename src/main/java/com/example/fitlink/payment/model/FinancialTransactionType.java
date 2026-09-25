package com.example.fitlink.payment.model;

/**
 * Which way one movement of money went (phase_br). Every movement is one of
 * four, and each names who it came from and who it went to:
 * <ul>
 *   <li>{@link #CLIENT_PAYMENT} — client to FitLink (card/credit, held in admin
 *       credit) or, for cash, client straight to the coach or gym.</li>
 *   <li>{@link #COACH_PAYOUT} — admin credit to a coach.</li>
 *   <li>{@link #GYM_PAYOUT} — admin credit to a gym.</li>
 *   <li>{@link #CLIENT_REFUND} — back to the client, out of admin credit while
 *       held, off the coach and gym once it was theirs.</li>
 * </ul>
 */
public enum FinancialTransactionType {
    CLIENT_PAYMENT,
    COACH_PAYOUT,
    GYM_PAYOUT,
    CLIENT_REFUND
}
