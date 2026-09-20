package com.example.fitlink.appeal.model;

/** US-36 — lifecycle of a suspended user's appeal. */
public enum AppealStatus {
    PENDING,
    /** An admin reinstated the account on it. */
    APPROVED,
    /** An admin kept the suspension and said why (adminNotes). The account may appeal again. */
    REJECTED,
    /** The suspension ended some other way while it was open — lifted from the
     *  user list, or timed out (phase_bn). Nobody decided it. */
    CLOSED
}
