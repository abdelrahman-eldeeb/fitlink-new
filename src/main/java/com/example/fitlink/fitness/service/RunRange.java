package com.example.fitlink.fitness.service;

import com.example.fitlink.common.exception.BadRequestException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;

/**
 * The My Runs filter. Resolved on the server, in the app's zone, so "this
 * week" means the same thing to the totals and to the list.
 * A week starts on Monday, as on the client Home screen.
 */
public enum RunRange {
    WEEK("week"), MONTH("month"), LAST_30_DAYS("30d"), ALL("all");

    /** Stands in for "no lower bound" so every query has a real parameter. */
    static final LocalDateTime BEGINNING = LocalDateTime.of(1970, 1, 1, 0, 0);

    private final String key;

    RunRange(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static RunRange parse(String raw) {
        if (raw == null || raw.isBlank()) return ALL;
        for (RunRange r : values()) {
            if (r.key.equalsIgnoreCase(raw.trim())) return r;
        }
        throw new BadRequestException("Unknown range: " + raw + ". Use week, month, 30d or all.");
    }

    /** The first moment inside the range, or null for all time. */
    public LocalDateTime from(LocalDate today) {
        return switch (this) {
            case WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay();
            case MONTH -> today.withDayOfMonth(1).atStartOfDay();
            case LAST_30_DAYS -> today.minusDays(29).atStartOfDay();
            case ALL -> null;
        };
    }
}
