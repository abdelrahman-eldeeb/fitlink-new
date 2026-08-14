package com.example.fitlink.rating.model;

/**
 * The one definition of what counts as a low rating.
 *
 * A problem report is only offered on something the client rated poorly, and
 * that rule used to live in the frontend alone — which meant it was not a rule
 * at all. Anything calling the dispute endpoints directly could report a
 * problem on a five-star package, and did.
 *
 * Mirrored by LOW_RATING_THRESHOLD in the frontend's src/lib/rating.ts, which
 * decides whether to *offer* the report; this is what decides whether to
 * accept one.
 */
public final class RatingRules {
    private RatingRules() {}

    /** A rating of this many stars or fewer may also be reported as a problem. */
    public static final int LOW_RATING_THRESHOLD = 3;

    public static boolean isLow(Number stars) {
        return stars != null && stars.intValue() <= LOW_RATING_THRESHOLD;
    }
}
