package com.example.fitlink.fitness.model;

/**
 * What a connected provider is a source OF — which decides where its data
 * surfaces in the client app, and which data-fetching contract its
 * provider implementation has to satisfy.
 *
 * This is a property of the provider, not of a connection: every Strava
 * connection is an ACTIVITY source, always. That's why it lives on
 * {@link FitnessProviderType} and not in a database column — a column
 * would let two rows disagree about what Strava is.
 */
public enum FitnessProviderKind {

    /** Discrete recorded workouts (a run, a ride). Surfaces in "My Runs". */
    ACTIVITY,

    /** Continuous body/health telemetry from a worn device — steps, sleep,
     *  resting heart rate. Surfaces in "My Health" beside the client's own
     *  logged HealthMetric entries. */
    WEARABLE
}
