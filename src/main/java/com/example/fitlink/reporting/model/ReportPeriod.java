package com.example.fitlink.reporting.model;

import java.time.LocalDateTime;

/** Shared time window for every dashboard/report endpoint (US-29a/US-29b/
 *  US-30a/US-30b/US-32a). ALL means no lower bound. */
public enum ReportPeriod {
    /** Today only — the coach dashboard's tightest window. */
    DAY,
    WEEK,
    MONTH,
    YEAR,
    ALL;

    public LocalDateTime since() {
        LocalDateTime now = LocalDateTime.now();
        return switch (this) {
            case DAY -> now.toLocalDate().atStartOfDay();
            case WEEK -> now.minusWeeks(1);
            case MONTH -> now.minusMonths(1);
            case YEAR -> now.minusYears(1);
            case ALL -> LocalDateTime.of(2000, 1, 1, 0, 0);
        };
    }
}
