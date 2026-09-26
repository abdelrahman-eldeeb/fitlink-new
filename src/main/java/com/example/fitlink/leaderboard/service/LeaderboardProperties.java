package com.example.fitlink.leaderboard.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Every tunable number behind the Explore leaderboards, in one place
 * ({@code fitlink.leaderboard.*}). The defaults are the owner's brief of
 * 2026-09-26; a property overrides one without touching the code.
 *
 * <p>The two activation numbers are server-only. They decide whether the boards
 * exist at all and are never sent to a client, logged, or used in a score.
 */
@Getter
@Setter
@ConfigurationProperties("fitlink.leaderboard")
public class LeaderboardProperties {

    /** A coach counts toward activation once their credited earnings reach this. */
    private BigDecimal activationRevenueEgp = new BigDecimal("10000");

    /** How many such coaches switch the boards on. */
    private int activationCoachCount = 10;

    /** Performance is measured over this many days back from now (owner: 90). */
    private int windowDays = 90;

    /** Entries per board. */
    private int size = 10;

    /** How long a computed board is served before it is worked out again. 0 = never cached. */
    private int cacheSeconds = 900;

    /**
     * Ratings are smoothed toward this many "average" votes, so one five-star
     * review cannot outrank fifty 4.8s. See LeaderboardScoring.ratingScore.
     */
    private double ratingPriorVotes = 5;

    /** The star value those smoothing votes carry; also the score of a provider with no ratings. */
    private double ratingPriorStars = 3.5;

    private Weights coachWeights = new Weights(0.25, 0.25, 0.15, 0.15, 0.10, 0.10);

    private Weights gymWeights = new Weights(0.25, 0.25, 0.20, 0.10, 0.10, 0.10);

    /**
     * The share each normalised component (0..1) has in the final score. They
     * need not add up to 1 — the ranking only compares scores — but the
     * defaults do, so a score reads as a fraction of a perfect provider.
     */
    @Getter
    @Setter
    public static class Weights {
        /** Completed sessions / classes / visits (coach) or completed classes + gym entries (gym). */
        private double completed;
        /** Smoothed average star rating. */
        private double rating;
        /** Distinct clients served. */
        private double clients;
        /** Share of those clients who came back at least once more. */
        private double retention;
        /** Completed ÷ (completed + cancelled by the provider). */
        private double completion;
        /** Share of the window's weeks with at least one completed session. */
        private double consistency;

        public Weights() {}

        public Weights(double completed, double rating, double clients,
                       double retention, double completion, double consistency) {
            this.completed = completed;
            this.rating = rating;
            this.clients = clients;
            this.retention = retention;
            this.completion = completion;
            this.consistency = consistency;
        }
    }
}
