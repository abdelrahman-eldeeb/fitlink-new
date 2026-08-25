package com.example.fitlink.payment.model;

/** Where a recorded payment's money physically sits. See Payment.settlementStatus. */
public enum SettlementStatus {
    /** Charged and split, but parked in the platform's holding account until
     *  the transaction's QR credential is scanned. */
    HELD,
    /** In the earner's own balance, spendable. */
    RELEASED
}
