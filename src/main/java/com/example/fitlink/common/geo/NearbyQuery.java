package com.example.fitlink.common.geo;

import com.example.fitlink.common.exception.BadRequestException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * The location dimension of a discovery request — gym search, coach search and
 * coach recommendations all take the same four optional parameters and hand
 * them here, so "nearby" means one thing everywhere.
 *
 * <ul>
 *   <li>{@code latitude}/{@code longitude} — the client's current position.
 *       Search input only: it is never written anywhere, and never echoed
 *       back (a result carries the provider's location and a distance).</li>
 *   <li>{@code radiusKm} — optional hard cut-off. Providers farther away, or
 *       with no location at all, are left out.</li>
 *   <li>{@code sort=distance} — nearest first. Providers without a location
 *       keep their place relative to each other, after every located one.
 *       Without it the endpoint's own order stands and distance is only
 *       reported.</li>
 * </ul>
 *
 * Every other filter (name, city, rating, specialty…) has already run by the
 * time a list reaches {@link #apply}; location narrows and reorders what they
 * left, it never widens it.
 */
public record NearbyQuery(GeoPoint origin, Double radiusKm, boolean nearestFirst) {

    /** Enough for greater Alexandria and its outskirts; anything wider is a
     *  malformed request rather than a search. */
    public static final double MAX_RADIUS_KM = 200;

    public static final NearbyQuery NONE = new NearbyQuery(null, null, false);

    public static NearbyQuery of(Double latitude, Double longitude, Double radiusKm, String sort) {
        GeoPoint origin = GeoPoint.ofNullable(latitude, longitude);
        boolean nearestFirst;
        if (sort == null || sort.isBlank()) nearestFirst = false;
        else if ("distance".equalsIgnoreCase(sort.trim())) nearestFirst = true;
        else throw new BadRequestException("Unknown sort: use 'distance' or leave it out");

        if (radiusKm != null) {
            if (!Double.isFinite(radiusKm) || radiusKm <= 0 || radiusKm > MAX_RADIUS_KM) {
                throw new BadRequestException("radiusKm must be above 0 and at most " + (int) MAX_RADIUS_KM);
            }
        }
        if (origin == null && (radiusKm != null || nearestFirst)) {
            throw new BadRequestException("A distance filter or sort needs latitude and longitude");
        }
        return new NearbyQuery(origin, radiusKm, nearestFirst);
    }

    public boolean hasOrigin() {
        return origin != null;
    }

    /** One result and its distance from the client — null when either side
     *  has no location. */
    public record Ranked<T>(T item, Double distanceKm) {}

    public <T> List<Ranked<T>> apply(List<T> items, Function<T, GeoPoint> locationOf) {
        List<Ranked<T>> out = new ArrayList<>(items.size());
        for (T item : items) {
            Double km = null;
            if (origin != null) {
                GeoPoint at = locationOf.apply(item);
                if (at != null) km = GeoDistance.roundKm(GeoDistance.km(origin, at));
            }
            if (radiusKm != null && (km == null || km > radiusKm)) continue;
            out.add(new Ranked<>(item, km));
        }
        if (nearestFirst) {
            // List.sort is stable, so equal keys — and every unlocated
            // provider — keep the order the endpoint produced.
            out.sort(Comparator.comparing(Ranked::distanceKm,
                    Comparator.nullsLast(Comparator.naturalOrder())));
        }
        return out;
    }
}
