package com.example.fitlink.common.geo;

import com.example.fitlink.common.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** The one distance every discovery surface uses, and the request rules
 *  around it (phase_by). */
class GeoDistanceTest {

    private static final GeoPoint ALEXANDRIA = new GeoPoint(31.2001, 29.9187);
    private static final GeoPoint CAIRO = new GeoPoint(30.0444, 31.2357);

    @Test
    @DisplayName("the same point is 0 km away")
    void samePoint() {
        assertThat(GeoDistance.km(ALEXANDRIA, ALEXANDRIA)).isCloseTo(0.0, within(1e-9));
    }

    @Test
    @DisplayName("known pairs come out at their real great-circle distance")
    void knownPairs() {
        // Alexandria–Cairo is ~179 km as the crow flies.
        assertThat(GeoDistance.km(ALEXANDRIA, CAIRO)).isCloseTo(179.5, within(1.5));
        // Symmetric.
        assertThat(GeoDistance.km(CAIRO, ALEXANDRIA)).isCloseTo(GeoDistance.km(ALEXANDRIA, CAIRO), within(1e-9));
        // One degree of latitude is ~111.2 km anywhere.
        assertThat(GeoDistance.km(new GeoPoint(31, 30), new GeoPoint(32, 30))).isCloseTo(111.2, within(0.1));
    }

    @Test
    @DisplayName("a degree of longitude is shorter than a degree of latitude — no flat-plane maths")
    void notEuclidean() {
        double eastWest = GeoDistance.km(new GeoPoint(31, 30), new GeoPoint(31, 31));
        double northSouth = GeoDistance.km(new GeoPoint(31, 30), new GeoPoint(32, 30));
        // cos(31°) ≈ 0.857: raw degree differences would call these equal.
        assertThat(eastWest).isCloseTo(northSouth * Math.cos(Math.toRadians(31)), within(0.5));
    }

    @Test
    @DisplayName("out-of-range, non-finite and half-given coordinates are rejected")
    void validation() {
        assertThatThrownBy(() -> new GeoPoint(90.0001, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> new GeoPoint(-91, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> new GeoPoint(0, 180.5)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> new GeoPoint(0, -181)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> new GeoPoint(Double.NaN, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> GeoPoint.ofNullable(31.0, null)).isInstanceOf(BadRequestException.class);
        assertThat(GeoPoint.ofNullable(null, null)).isNull();
        // The edges themselves are real places.
        assertThat(new GeoPoint(90, 180)).isNotNull();
        assertThat(new GeoPoint(-90, -180)).isNotNull();
    }

    @Test
    @DisplayName("radius and sort need a position; radius must be positive and bounded; unknown sort refused")
    void queryValidation() {
        assertThatThrownBy(() -> NearbyQuery.of(null, null, 5.0, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> NearbyQuery.of(null, null, null, "distance")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> NearbyQuery.of(31.0, 29.9, 0.0, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> NearbyQuery.of(31.0, 29.9, -2.0, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> NearbyQuery.of(31.0, 29.9, 201.0, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> NearbyQuery.of(31.0, 29.9, null, "price")).isInstanceOf(BadRequestException.class);
        assertThat(NearbyQuery.of(null, null, null, null).hasOrigin()).isFalse();
        assertThat(NearbyQuery.of(31.0, 29.9, 200.0, "DISTANCE").nearestFirst()).isTrue();
    }

    @Test
    @DisplayName("nearest first; unlocated keep their order after the located; radius drops far and unlocated")
    void applyOrdersAndFilters() {
        Map<String, GeoPoint> at = new java.util.HashMap<>();
        at.put("far", new GeoPoint(31.30, 30.05));
        at.put("near", new GeoPoint(31.201, 29.919));
        at.put("mid", new GeoPoint(31.23, 29.96));
        List<String> items = Arrays.asList("noPin1", "far", "near", "noPin2", "mid");

        var sorted = NearbyQuery.of(ALEXANDRIA.latitude(), ALEXANDRIA.longitude(), null, "distance")
                .apply(items, at::get);
        assertThat(sorted).extracting(NearbyQuery.Ranked::item)
                .containsExactly("near", "mid", "far", "noPin1", "noPin2");
        assertThat(sorted.get(0).distanceKm()).isLessThan(0.2);
        assertThat(sorted.get(3).distanceKm()).isNull();

        // Without sort=distance the endpoint's order stands; distance is only reported.
        var unsorted = NearbyQuery.of(ALEXANDRIA.latitude(), ALEXANDRIA.longitude(), null, null)
                .apply(items, at::get);
        assertThat(unsorted).extracting(NearbyQuery.Ranked::item).containsExactlyElementsOf(items);

        var within6 = NearbyQuery.of(ALEXANDRIA.latitude(), ALEXANDRIA.longitude(), 6.0, "distance")
                .apply(items, at::get);
        assertThat(within6).extracting(NearbyQuery.Ranked::item).containsExactly("near", "mid");

        // No position: nothing changes and nothing has a distance.
        var none = NearbyQuery.NONE.apply(items, at::get);
        assertThat(none).extracting(NearbyQuery.Ranked::item).containsExactlyElementsOf(items);
        assertThat(none).allMatch(r -> r.distanceKm() == null);
    }
}
