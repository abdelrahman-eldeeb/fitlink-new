package com.example.fitlink.leaderboard.dto;

import java.util.List;

/**
 * What Explore receives: whether the boards exist, and each board's ranked
 * entries with public card fields only. Deliberately nothing else — no score,
 * no component values, no revenue, no activation numbers — so nothing the
 * ranking is built from can be read off the wire.
 */
public final class LeaderboardDtos {
    private LeaderboardDtos() {}

    public record LeaderboardEntry(int rank, Long id, String name, String image) {}

    public record LeaderboardsResponse(boolean enabled, List<LeaderboardEntry> coaches,
                                       List<LeaderboardEntry> gyms) {
        /** Before activation: no boards, and no hint of why or how close. */
        public static LeaderboardsResponse hidden() {
            return new LeaderboardsResponse(false, List.of(), List.of());
        }
    }
}
