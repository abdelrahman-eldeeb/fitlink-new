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

    public static boolean isWithinPenaltyWindow(LocalDateTime scheduledStart) {
        return scheduledStart.isBefore(LocalDateTime.now().plusHours(PENALTY_WINDOW_HOURS));
    }
}
