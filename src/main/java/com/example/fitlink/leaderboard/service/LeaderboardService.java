package com.example.fitlink.leaderboard.service;

import com.example.fitlink.leaderboard.dto.LeaderboardDtos.LeaderboardEntry;
import com.example.fitlink.leaderboard.dto.LeaderboardDtos.LeaderboardsResponse;
import com.example.fitlink.leaderboard.service.LeaderboardQueries.Card;
import com.example.fitlink.leaderboard.service.LeaderboardScoring.Candidate;
import com.example.fitlink.leaderboard.service.LeaderboardScoring.Scored;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The Explore leaderboards (owner brief 2026-09-26).
 *
 * <p><b>The switch.</b> The boards do not exist until at least
 * {@code activationCoachCount} coaches each have {@code activationRevenueEgp}
 * of credited earnings. The first time that holds, a row in
 * {@code leaderboard_state} records it and the boards stay on from then on,
 * whatever the count does later. Until then the answer is
 * {@link LeaderboardsResponse#hidden()} — no count, no threshold, no "soon".
 *
 * <p><b>The ranking.</b> Performance over the last {@code windowDays}, scored by
 * {@link LeaderboardScoring}; revenue is never an input. Coaches and gyms are
 * scored separately, each against their own kind.
 *
 * <p><b>Cost.</b> A board is a few aggregate statements, then name and image for
 * the ten winners only. The result is held in memory for {@code cacheSeconds}
 * (per instance), so Explore normally costs nothing; a ranking may therefore be
 * up to that old — the brief's "acceptable staleness" window.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaderboardService {

    private final LeaderboardQueries queries;
    private final LeaderboardProperties props;

    private record Snapshot(LeaderboardsResponse response, long computedAtNanos) {}

    private volatile Snapshot cached;

    public LeaderboardsResponse current() {
        Snapshot s = cached;
        long now = System.nanoTime();
        if (s != null && props.getCacheSeconds() > 0
                && now - s.computedAtNanos() < props.getCacheSeconds() * 1_000_000_000L) {
            return s.response();
        }
        LeaderboardsResponse fresh = compute();
        cached = new Snapshot(fresh, now);
        return fresh;
    }

    private LeaderboardsResponse compute() {
        if (!enabled()) return LeaderboardsResponse.hidden();

        LocalDateTime since = LocalDateTime.now().minusDays(props.getWindowDays());
        return new LeaderboardsResponse(true,
                board(queries.coachCandidates(since), props.getCoachWeights(), queries::coachCards),
                board(queries.gymCandidates(since), props.getGymWeights(), queries::gymCards));
    }

    /** On once the condition has ever held; checked against the ledger only until then. */
    private boolean enabled() {
        if (queries.isActivated()) return true;
        int qualifying = queries.coachesWithCreditedEarningsAtLeast(props.getActivationRevenueEgp());
        if (qualifying < props.getActivationCoachCount()) return false;
        queries.activate(LocalDateTime.now());
        // No figures in the log: which coaches qualified, and on what, stays private.
        log.info("Explore leaderboards switched on");
        return true;
    }

    private List<LeaderboardEntry> board(List<Candidate> candidates, LeaderboardProperties.Weights weights,
                                         Function<List<Long>, Map<Long, Card>> cards) {
        List<Scored> ranked = LeaderboardScoring.rank(candidates, weights, props.getWindowDays(),
                props.getRatingPriorVotes(), props.getRatingPriorStars(), props.getSize());
        Map<Long, Card> shown = cards.apply(ranked.stream().map(s -> s.candidate().id()).toList());

        List<LeaderboardEntry> entries = new ArrayList<>(ranked.size());
        for (Scored s : ranked) {
            Card card = shown.get(s.candidate().id());
            if (card == null) continue; // removed between the two reads
            entries.add(new LeaderboardEntry(entries.size() + 1, s.candidate().id(), card.name(), card.image()));
        }
        return entries;
    }
}
