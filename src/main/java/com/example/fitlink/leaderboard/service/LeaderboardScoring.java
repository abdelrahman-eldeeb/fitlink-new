package com.example.fitlink.leaderboard.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/**
 * The performance score behind both Explore leaderboards — pure arithmetic, no
 * database, so the ranking rules are unit-tested on their own.
 *
 * <p>Six components, each brought to 0..1 before weighting, because the raw
 * numbers live on unrelated scales (a count of sessions, a star average, a
 * ratio):
 * <ul>
 *   <li><b>completed</b> — this provider's completed count ÷ the highest count
 *       among the candidates;</li>
 *   <li><b>rating</b> — the smoothed star average ÷ 5 ({@link #ratingScore});</li>
 *   <li><b>clients</b> — distinct clients ÷ the highest among the candidates;</li>
 *   <li><b>retention</b> — clients who came back at least once more ÷ clients;</li>
 *   <li><b>completion</b> — completed ÷ (completed + cancelled by the provider);</li>
 *   <li><b>consistency</b> — weeks with activity ÷ weeks in the window.</li>
 * </ul>
 * Money is not an input to any of them: {@link Candidate} has no field that
 * could carry it.
 *
 * <p>Ties are broken deterministically — completion, then rating, then completed
 * count, then the lower id (the older profile) — so the same data always gives
 * the same board.
 */
public final class LeaderboardScoring {

    private LeaderboardScoring() {}

    /** What one coach or gym did inside the window. Activity only — see the class note. */
    public record Candidate(long id, long completed, long clients, long repeatClients,
                            long providerCancelled, long activeWeeks,
                            BigDecimal averageRating, int ratingCount) {}

    /** A candidate with its score. The score stays on the server. */
    public record Scored(Candidate candidate, BigDecimal score, double completion, double rating) {}

    /**
     * The top {@code limit} candidates, best first. Candidates with nothing
     * completed in the window are not ranked at all.
     */
    public static List<Scored> rank(List<Candidate> candidates, LeaderboardProperties.Weights w,
                                    int windowDays, double priorVotes, double priorStars, int limit) {
        List<Candidate> active = candidates.stream().filter(c -> c.completed() > 0).toList();
        long maxCompleted = active.stream().mapToLong(Candidate::completed).max().orElse(1);
        long maxClients = Math.max(1, active.stream().mapToLong(Candidate::clients).max().orElse(1));
        double weeksInWindow = Math.max(1, Math.ceil(windowDays / 7.0));

        return active.stream()
                .map(c -> {
                    double completion = ratio(c.completed(), c.completed() + c.providerCancelled());
                    double rating = ratingScore(c.averageRating(), c.ratingCount(), priorVotes, priorStars);
                    double raw = w.getCompleted() * ratio(c.completed(), maxCompleted)
                            + w.getRating() * rating
                            + w.getClients() * ratio(c.clients(), maxClients)
                            + w.getRetention() * ratio(c.repeatClients(), c.clients())
                            + w.getCompletion() * completion
                            + w.getConsistency() * Math.min(1.0, c.activeWeeks() / weeksInWindow);
                    // Rounded so two providers whose numbers are equal on paper
                    // cannot be split by the last bit of a double.
                    BigDecimal score = BigDecimal.valueOf(raw).setScale(9, RoundingMode.HALF_UP);
                    return new Scored(c, score, completion, rating);
                })
                .sorted(ORDER)
                .limit(limit)
                .toList();
    }

    static final Comparator<Scored> ORDER = Comparator
            .comparing(Scored::score).reversed()
            .thenComparing(Comparator.comparingDouble(Scored::completion).reversed())
            .thenComparing(Comparator.comparingDouble(Scored::rating).reversed())
            .thenComparing(Comparator.comparingLong((Scored s) -> s.candidate().completed()).reversed())
            .thenComparingLong(s -> s.candidate().id());

    /**
     * A Bayesian average on a 0..1 scale: the provider's stars blended with
     * {@code priorVotes} imaginary votes of {@code priorStars}. With no ratings
     * this is just the prior — neither a reward nor a penalty — and the more
     * real ratings there are, the more they speak for themselves.
     */
    static double ratingScore(BigDecimal average, int count, double priorVotes, double priorStars) {
        double stars = average == null || count <= 0 ? 0 : average.doubleValue();
        int n = Math.max(0, count);
        double smoothed = (priorVotes * priorStars + stars * n) / (priorVotes + n);
        return Math.max(0, Math.min(1, smoothed / 5.0));
    }

    private static double ratio(long part, long whole) {
        return whole <= 0 ? 0 : Math.min(1.0, (double) part / whole);
    }
}
