package com.example.fitlink.common.geo;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.user.model.CoachProfile;

/**
 * Where a provider is, read from what is stored — the single answer every
 * discovery surface and every response uses.
 */
public final class ProviderLocations {

    private ProviderLocations() {}

    public static GeoPoint of(Gym gym) {
        return gym == null ? null : GeoPoint.stored(gym.getLatitude(), gym.getLongitude());
    }

    /** The coach's own pin; failing that, a gym-employed coach is found at
     *  their gym. Derived, not copied, so a gym moving its pin moves its
     *  coaches with it and there is no second copy to go stale. */
    public static GeoPoint of(CoachProfile coach) {
        GeoPoint own = ownOf(coach);
        return own != null ? own : of(coach.getAffiliatedGym());
    }

    public static GeoPoint ownOf(CoachProfile coach) {
        return GeoPoint.stored(coach.getLatitude(), coach.getLongitude());
    }
}
