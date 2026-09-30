package com.example.fitlink.common.geo;

import com.example.fitlink.common.exception.BadRequestException;

/**
 * A WGS84 coordinate. Construction validates the range, so a GeoPoint that
 * exists is a real place — callers never re-check.
 *
 * Used for two different things that must not be confused: a client's current
 * position (search input, never stored) and a provider's registered location
 * (stored on the gym / coach row). The type is the same; where it comes from
 * and where it may be written is what differs.
 */
public record GeoPoint(double latitude, double longitude) {

    public GeoPoint {
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90) {
            throw new BadRequestException("Latitude must be between -90 and 90");
        }
        if (!Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new BadRequestException("Longitude must be between -180 and 180");
        }
    }

    /**
     * Both halves or neither. One without the other is a malformed request,
     * not "no location" — it would otherwise silently drop the distance sort.
     */
    public static GeoPoint ofNullable(Double latitude, Double longitude) {
        if (latitude == null && longitude == null) return null;
        if (latitude == null || longitude == null) {
            throw new BadRequestException("Send latitude and longitude together");
        }
        return new GeoPoint(latitude, longitude);
    }

    /** A stored pair, read back from a row the database has already checked. */
    public static GeoPoint stored(Double latitude, Double longitude) {
        return latitude == null || longitude == null ? null : new GeoPoint(latitude, longitude);
    }
}
