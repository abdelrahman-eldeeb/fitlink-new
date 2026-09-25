package com.example.fitlink.pkg.model;

/** A walk-in on a package pass (phase_bs). */
public enum PackageVisitStatus {
    /** Scanned in. On a session-count package, waiting for the coach. */
    ATTENDED,
    /** The coach marked it completed; a session-count package lost one. */
    COMPLETED,
    /** The coach said it didn't happen; nothing taken. */
    CANCELLED
}
