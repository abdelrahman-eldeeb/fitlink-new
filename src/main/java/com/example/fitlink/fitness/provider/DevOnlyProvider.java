package com.example.fitlink.fitness.provider;

/**
 * Marks a development stand-in for a provider (MockStravaProvider,
 * MockWhoopProvider). The connections list reports it as {@code mock}, so the
 * app labels its data, and ProductionSafetyCheck refuses to start production
 * with any of them switched on.
 */
public interface DevOnlyProvider {
}
