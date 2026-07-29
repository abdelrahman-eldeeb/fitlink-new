package com.example.fitlink.rating.service;

import java.util.Set;

/**
 * US-34 — a simple keyword-based first pass so obviously offensive or spammy
 * reviews don't go straight to public visibility. Deliberately basic (no ML,
 * no external service) - it only needs to catch clear cases and queue them
 * for a human to make the real call.
 */
final class ReviewModerationUtil {
    private ReviewModerationUtil() {}

    private static final Set<String> BLOCKED_WORDS = Set.of(
            "fuck", "shit", "asshole", "bitch", "bastard", "scam", "fraud", "fake reviews"
    );

    static boolean isFlagged(String reviewText) {
        if (reviewText == null || reviewText.isBlank()) return false;
        String lower = reviewText.toLowerCase();
        return BLOCKED_WORDS.stream().anyMatch(lower::contains);
    }
}
