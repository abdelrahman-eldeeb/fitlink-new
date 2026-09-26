package com.example.fitlink.banner.model;

import com.example.fitlink.user.model.UserRole;

/**
 * Whose home page a banner is on (owner decision 2026-09-26): clients, coaches
 * and gyms each have their own banners, and nobody sees another role's.
 *
 * The audience is never taken from a request on the read side — it is the
 * caller's own role ({@link #of}), so a coach cannot ask for client banners.
 */
public enum BannerAudience {
    CLIENT,
    COACH,
    GYM;

    /** The audience a signed-in account reads, or null for one with no home
     *  page of this kind (admin). */
    public static BannerAudience of(UserRole role) {
        return switch (role) {
            case CLIENT -> CLIENT;
            case COACH -> COACH;
            case GYM_MANAGER -> GYM;
            case ADMIN -> null;
        };
    }
}
