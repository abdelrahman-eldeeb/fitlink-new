package com.example.fitlink.banner.model;

/**
 * Where a banner's button goes.
 *
 * Each destination belongs to one audience — a coach's banner cannot send them
 * to the client coach search, which they could not open. Four of them point at
 * one record ({@link #target}); the rest are screens. The frontend owns the
 * mapping to routes (lib/bannerDestinations.ts), so the server stores intent,
 * never a URL.
 */
public enum BannerDestination {
    /** No button: the banner is an announcement. Allowed for every audience. */
    NONE(null, Target.NONE),

    // ── client home ──────────────────────────────────────────────────────
    COACH_LIST(BannerAudience.CLIENT, Target.NONE),
    COACH_PROFILE(BannerAudience.CLIENT, Target.COACH),
    GYM_LIST(BannerAudience.CLIENT, Target.NONE),
    GYM_PROFILE(BannerAudience.CLIENT, Target.GYM),
    CLASS_LIST(BannerAudience.CLIENT, Target.NONE),
    CLASS_DETAILS(BannerAudience.CLIENT, Target.CLASS),

    // ── coach home ───────────────────────────────────────────────────────
    MY_PACKAGES(BannerAudience.COACH, Target.NONE),
    MY_AVAILABILITY(BannerAudience.COACH, Target.NONE),
    MY_CLASSES(BannerAudience.COACH, Target.NONE),
    HIRING(BannerAudience.COACH, Target.NONE),
    EARNINGS(BannerAudience.COACH, Target.NONE),
    FIND_CLIENTS(BannerAudience.COACH, Target.NONE),
    TEMPLATES(BannerAudience.COACH, Target.NONE),

    // ── gym home ─────────────────────────────────────────────────────────
    GYM_CLASSES(BannerAudience.GYM, Target.NONE),
    GYM_MEMBERSHIPS(BannerAudience.GYM, Target.NONE),
    GYM_PACKAGES(BannerAudience.GYM, Target.NONE),
    GYM_COACHES(BannerAudience.GYM, Target.NONE),
    FIND_COACHES(BannerAudience.GYM, Target.NONE),
    GYM_REVENUE(BannerAudience.GYM, Target.NONE),
    GYM_TOUR(BannerAudience.GYM, Target.NONE);

    /** The record kind a destination opens, when it opens one. */
    public enum Target { NONE, COACH, GYM, CLASS }

    /** null = every audience. */
    private final BannerAudience audience;
    private final Target target;

    BannerDestination(BannerAudience audience, Target target) {
        this.audience = audience;
        this.target = target;
    }

    public Target target() {
        return target;
    }

    public boolean needsTarget() {
        return target != Target.NONE;
    }

    public boolean allowedFor(BannerAudience a) {
        return audience == null || audience == a;
    }
}
