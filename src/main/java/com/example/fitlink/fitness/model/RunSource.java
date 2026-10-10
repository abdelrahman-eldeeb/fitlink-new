package com.example.fitlink.fitness.model;

/**
 * Where a stored run came from. STRAVA is imported; MANUAL is reserved for
 * runs a client types in themselves (no endpoint yet) and carries no
 * source activity id.
 */
public enum RunSource {
    STRAVA,
    MANUAL
}
