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
public enum RegistrationStatus {
    REGISTERED,
    CANCELLED,
    ATTENDED,
    FULL
}
