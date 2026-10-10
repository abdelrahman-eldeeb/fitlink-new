package com.example.fitlink.fitness.service;

/**
 * Pace and speed, in one place so the list, the detail and the totals can
 * never disagree. Null in, null out: a run without a distance or a time has
 * no pace, which is different from a pace of zero.
 */
public final class RunMath {

    private RunMath() {}

    /** Seconds per kilometre over moving time. */
    public static Double paceSecondsPerKm(Number meters, Number movingSeconds) {
        if (meters == null || movingSeconds == null) return null;
        double m = meters.doubleValue(), s = movingSeconds.doubleValue();
        if (m <= 0 || s <= 0) return null;
        return s / (m / 1000.0);
    }

    /** Metres per second over moving time. */
    public static Double speedMps(Number meters, Number movingSeconds) {
        if (meters == null || movingSeconds == null) return null;
        double m = meters.doubleValue(), s = movingSeconds.doubleValue();
        if (m <= 0 || s <= 0) return null;
        return m / s;
    }
}
