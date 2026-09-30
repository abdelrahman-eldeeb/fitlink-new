package com.example.fitlink.common.geo;

/**
 * Body of PUT /api/gyms/{id}/location and PUT /api/coaches/{id}/location — a
 * provider setting its own fixed location from the pin on its profile. Both
 * null clears it. Validated through {@link GeoPoint#ofNullable}.
 */
public record LocationRequest(Double latitude, Double longitude) {}
