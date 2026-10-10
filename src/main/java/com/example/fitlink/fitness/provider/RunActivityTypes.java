package com.example.fitlink.fitness.provider;

import java.util.Set;

/**
 * Which provider activity types FitLink imports as runs — the one place this
 * is decided. Strava's {@code sport_type} names; add one here and every sync
 * and webhook picks it up.
 */
public final class RunActivityTypes {

    private RunActivityTypes() {}

    private static final Set<String> RUNS = Set.of("Run", "TrailRun", "VirtualRun");

    public static boolean isRun(String providerType) {
        return providerType != null && RUNS.contains(providerType);
    }
}
