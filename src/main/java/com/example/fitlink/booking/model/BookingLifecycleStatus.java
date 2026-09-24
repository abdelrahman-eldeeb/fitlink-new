package com.example.fitlink.booking.model;

import java.time.LocalDateTime;

/**
 * Where a booking is in its life, as every screen shows it.
 *
 * <pre>
 *   UPCOMING ──start time──▶ ACTIVE ──QR scanned──▶ ATTENDED ──coach completes──▶ COMPLETED
 *   (a scan before the start goes straight from UPCOMING to ATTENDED)
 *   admin: UPCOMING / ACTIVE / ATTENDED ──▶ CANCELLED     UPCOMING / ACTIVE ──▶ NO_SHOW
 * </pre>
 *
 * <p>Derived here, on the server, from what is stored — never on a device's
 * clock. ACTIVE needs no job to flip it: a booking read at 18:05 whose session
 * starts at 18:00 is ACTIVE for everyone who reads it. The end time plays no
 * part: an attended session stays ATTENDED until its coach marks it completed.
 */
public enum BookingLifecycleStatus {
    UPCOMING,
    ACTIVE,
    ATTENDED,
    COMPLETED,
    CANCELLED,
    NO_SHOW;

    /** The three a client, coach or gym sees under Upcoming. */
    public boolean isLive() {
        return this == UPCOMING || this == ACTIVE || this == ATTENDED;
    }

    public static BookingLifecycleStatus of(Booking booking, LocalDateTime now) {
        return switch (booking.getStatus()) {
            case CANCELLED -> CANCELLED;
            case NO_SHOW   -> NO_SHOW;
            case COMPLETED -> COMPLETED;
            case CONFIRMED -> booking.getAttendedAt() != null ? ATTENDED
                    : now.isBefore(booking.getScheduledStart()) ? UPCOMING
                    : ACTIVE;
        };
    }

    public static BookingLifecycleStatus of(Booking booking) {
        return of(booking, LocalDateTime.now());
    }

    /**
     * The same rules for a class place (phase_bp): the class start makes it
     * ACTIVE, its QR scan ATTENDED, and only the coach's completion COMPLETED.
     * Null for a FULL row — a refused attempt, not a place.
     */
    public static BookingLifecycleStatus of(com.example.fitlink.schedule.model.ClassRegistration registration,
                                            LocalDateTime now) {
        var schedule = registration.getClassSchedule();
        return switch (registration.getStatus()) {
            case FULL -> null;
            case CANCELLED -> CANCELLED;
            case NO_SHOW -> NO_SHOW;
            case COMPLETED -> COMPLETED;
            case REGISTERED -> registration.getAttendedAt() != null ? ATTENDED
                    : now.isBefore(schedule.getClassDate().atTime(schedule.getStartTime())) ? UPCOMING
                    : ACTIVE;
        };
    }

    public static BookingLifecycleStatus of(com.example.fitlink.schedule.model.ClassRegistration registration) {
        return of(registration, LocalDateTime.now());
    }
}
