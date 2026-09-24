package com.example.fitlink.booking.model;

/**
 * Stored state of a session booking (US-05a).
 *
 * <p>CONFIRMED is every live booking. Whether a live booking is UPCOMING,
 * ACTIVE or ATTENDED is derived from its start time and attendance, not
 * stored — see {@link BookingLifecycleStatus}. CANCELLED and NO_SHOW are
 * terminal: nothing automatic moves a booking out of either.
 */
public enum BookingStatus {
    CONFIRMED,
    CANCELLED,
    COMPLETED,
    /** Admin marked the client as not having turned up (owner decision 2026-09-23). */
    NO_SHOW
}
