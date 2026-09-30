package com.example.fitlink.common.geo;

/**
 * Great-circle distance by the Haversine formula — the one distance every
 * location-aware surface uses (Home rails, Explore lists, Explore maps), so
 * they can never disagree about what is nearest.
 *
 * Latitude/longitude are angles on a sphere, not x/y on a plane: a degree of
 * longitude is ~111 km at the equator and ~94 km in Alexandria, so a plain
 * Euclidean difference of degrees would rank providers wrongly.
 */
public final class GeoDistance {

    /** Mean Earth radius (IUGG). The spherical model is within ~0.5% of the
     *  ellipsoid — far below anything a "2.4 km away" label can show. */
    static final double EARTH_RADIUS_KM = 6371.0088;

    private GeoDistance() {}

    public static double km(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.latitude());
        double lat2 = Math.toRadians(b.latitude());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(b.longitude() - a.longitude());
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    /** Two decimals — ten metres, which is already finer than a phone's fix. */
    public static double roundKm(double km) {
        return Math.round(km * 100.0) / 100.0;
    }
}
