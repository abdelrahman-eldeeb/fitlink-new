package com.example.fitlink.schedule.model;

/**
 * Status of a client's registration attempt to a gym class (US-08).
 * FULL is special: it doesn't represent a successful registration at all -
 * it's a recorded ATTEMPT that failed because the class had no slots left
 * (see ClassRegistrationServiceImpl.register()). Kept as a row instead of
 * just being a thrown exception with nothing persisted, so there's a data
 * trail of demand for classes that are consistently overbooked - useful
 * later for deciding which classes need a bigger room, or whether to build
 * a waitlist for them.
 */
/*
 * The place's life follows a session booking's (phase_bp, owner 2026-09-24):
 * REGISTERED is every live place — UPCOMING, ACTIVE or ATTENDED, told apart by
 * the class start and the place's attended_at (BookingLifecycleStatus.of).
 * COMPLETED is set only by the class's coach (the gym for a class with no
 * coach) after the QR was scanned, or by an admin. CANCELLED and NO_SHOW are
 * terminal; nothing automatic leaves them. ATTENDED is no longer stored: it
 * used to mean "done", and phase_bp turned those rows into COMPLETED.
 */
public enum RegistrationStatus {
    REGISTERED,
    CANCELLED,
    COMPLETED,
    /** Admin marked the client as not having come. */
    NO_SHOW,
    FULL
}
