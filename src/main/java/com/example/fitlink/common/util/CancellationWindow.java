package com.example.fitlink.common.util;

import java.time.LocalDateTime;

/** US-22a/US-16b — shared "is this cancellation happening within 2 hours
 *  of the session start" check, used by both the automatic penalty fee
 *  (regular bookings/classes) and the package cancellation-credit flow
 *  (package-paid bookings, where a coach decides instead of an automatic
 *  charge). */
public final class CancellationWindow {
    private CancellationWindow() {}

    public static final int PENALTY_WINDOW_HOURS = 2;

    /**
     * Package-paid sessions get their own, wider window.
     *
     * The consequence differs: a cash cancellation is charged a fee, whereas a
     * package one costs the client a session credit and leaves the coach to
     * decide whether to give it back. That decision needs more notice than a
     * simple fee does.
     */
    public static final int PACKAGE_WINDOW_HOURS = 4;

    public static boolean isWithinPenaltyWindow(LocalDateTime scheduledStart) {
        return scheduledStart.isBefore(LocalDateTime.now().plusHours(PENALTY_WINDOW_HOURS));
    }

    public static boolean isWithinPackageWindow(LocalDateTime scheduledStart) {
        return scheduledStart.isBefore(LocalDateTime.now().plusHours(PACKAGE_WINDOW_HOURS));
    }
}
