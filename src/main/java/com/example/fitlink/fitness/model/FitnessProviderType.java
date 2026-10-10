package com.example.fitlink.fitness.model;

/**
 * The third-party services a user can connect as a data source. Distinct
 * from {@link com.example.fitlink.user.model.OAuthProvider}: these prove
 * nothing about identity, they only grant read access to someone's data.
 *
 * <p>Garmin and Fitbit were once declared here as wearable sources for a
 * "My Health" view and removed unimplemented (the "no wearables" decision).
 * WHOOP reverses that, intentionally (owner, 2026-09-26): it feeds My Health
 * (phase_cg) through {@code HealthFitnessProvider}, reading recovery, sleep,
 * strain and workouts. Reading a band's data is still a different feature
 * from pushing a prescribed workout to it, and nothing here does the latter.
 *
 * <p>Daily steps did come back (2026-09-17), but not through this enum: they
 * are read on the phone from Apple Health / Health Connect and never reach the
 * server. See the frontend's {@code native/health/README.md}.
 */
public enum FitnessProviderType {

    /** Runs and rides. Self-serve app registration at strava.com/settings/api. */
    STRAVA,

    /** Recovery, sleep, strain, workouts → My Health (phase_cg). App
     *  registration at developer-dashboard.whoop.com. */
    WHOOP
}
