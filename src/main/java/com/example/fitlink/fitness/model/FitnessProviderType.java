package com.example.fitlink.fitness.model;

/**
 * The third-party services a user can connect as a data source. Distinct
 * from {@link com.example.fitlink.user.model.OAuthProvider}: these prove
 * nothing about identity, they only grant read access to someone's data.
 *
 * <p>Strava is the only one, by decision rather than by omission. Garmin and
 * Fitbit were declared here as WEARABLE sources that would feed a "My Health"
 * view, and both were removed along with that idea: the product direction is
 * that FitLink's own workout plans are the source of truth for what a client
 * should do, and the only outside data worth pulling in is the runs they
 * actually recorded. Neither provider ever had an implementation — they were
 * enum constants and nothing else — so nothing was lost by dropping them.
 *
 * <p>If a wearable is revisited, note what the removal established: reading a
 * band's daily step count is a different feature from pushing a prescribed
 * workout to it, and only the first is broadly supported by these vendors'
 * public APIs.
 *
 * <p>Daily steps did come back (2026-09-17), but not through this enum: they
 * are read on the phone from Apple Health / Health Connect and never reach the
 * server. See the frontend's {@code native/health/README.md}.
 */
public enum FitnessProviderType {

    /** Runs and rides. Self-serve app registration at strava.com/settings/api. */
    STRAVA
}
