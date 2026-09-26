package com.example.fitlink.leaderboard.service;

import com.example.fitlink.leaderboard.service.LeaderboardScoring.Candidate;
import com.example.fitlink.leaderboard.service.LeaderboardScoring.Scored;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/** The leaderboard ranking rules, without a database (phase_bx). */
class LeaderboardScoringTest {

    private static final LeaderboardProperties PROPS = new LeaderboardProperties();

    private static List<Scored> rank(List<Candidate> candidates) {
        return LeaderboardScoring.rank(candidates, PROPS.getCoachWeights(), PROPS.getWindowDays(),
                PROPS.getRatingPriorVotes(), PROPS.getRatingPriorStars(), PROPS.getSize());
    }

    private static List<Long> ids(List<Scored> ranked) {
        return ranked.stream().map(s -> s.candidate().id()).toList();
    }

    private static Candidate c(long id, long completed, long clients, long repeat, long cancelled, long weeks,
                               String rating, int ratings) {
        return new Candidate(id, completed, clients, repeat, cancelled, weeks,
                rating == null ? null : new BigDecimal(rating), ratings);
    }

    @Test
    @DisplayName("100 candidates: only the configured 10 come back, best first")
    void onlyTopTen() {
        List<Candidate> hundred = new ArrayList<>(LongStream.rangeClosed(1, 100)
                .mapToObj(i -> c(i, i, i, 0, 0, 1, "4.0", 3)).toList());
        Collections.shuffle(hundred);

        List<Scored> ranked = rank(hundred);

        assertThat(ranked).hasSize(10);
        assertThat(ids(ranked)).containsExactly(100L, 99L, 98L, 97L, 96L, 95L, 94L, 93L, 92L, 91L);
    }

    @Test
    @DisplayName("identical performance ties on score and is settled by the lower id, whatever the input order")
    void identicalScoresAreDeterministic() {
        Candidate a = c(7, 20, 10, 5, 1, 6, "4.5", 10);
        Candidate b = c(3, 20, 10, 5, 1, 6, "4.5", 10);

        List<Scored> one = rank(List.of(a, b));
        List<Scored> two = rank(List.of(b, a));

        assertThat(one.get(0).score()).isEqualByComparingTo(one.get(1).score());
        assertThat(ids(one)).containsExactly(3L, 7L);
        assertThat(ids(two)).containsExactly(3L, 7L);
    }

    @Test
    @DisplayName("equal score: the better completion rate goes first, before rating, count or id")
    void tieBreakOrder() {
        Scored higherCompletion = scored(9, "0.500000000", 0.9, 0.7, 10);
        Scored higherRating = scored(1, "0.500000000", 0.8, 0.9, 50);
        Scored moreCompleted = scored(2, "0.500000000", 0.8, 0.7, 30);
        Scored lowestId = scored(0, "0.500000000", 0.8, 0.7, 10);
        Scored lastById = scored(5, "0.500000000", 0.8, 0.7, 10);

        List<Scored> sorted = new ArrayList<>(List.of(lastById, lowestId, moreCompleted, higherRating, higherCompletion));
        sorted.sort(LeaderboardScoring.ORDER);

        assertThat(ids(sorted)).containsExactly(9L, 1L, 2L, 0L, 5L);
    }

    private static Scored scored(long id, String score, double completion, double rating, long completed) {
        return new Scored(c(id, completed, 1, 0, 0, 1, null, 0), new BigDecimal(score), completion, rating);
    }

    @Test
    @DisplayName("each component counts: cancelling on clients, fewer clients back, fewer active weeks each cost places")
    void componentsMatter() {
        Candidate base = c(1, 20, 10, 5, 0, 10, "4.5", 10);
        Candidate cancels = c(2, 20, 10, 5, 10, 10, "4.5", 10);
        Candidate noRepeat = c(3, 20, 10, 0, 0, 10, "4.5", 10);
        Candidate sporadic = c(4, 20, 10, 5, 0, 1, "4.5", 10);

        assertThat(ids(rank(List.of(cancels, base)))).containsExactly(1L, 2L);
        assertThat(ids(rank(List.of(noRepeat, base)))).containsExactly(1L, 3L);
        assertThat(ids(rank(List.of(sporadic, base)))).containsExactly(1L, 4L);
    }

    @Test
    @DisplayName("ratings are smoothed: one 5-star review does not beat fifty 4.8s")
    void ratingSmoothing() {
        double single = LeaderboardScoring.ratingScore(new BigDecimal("5.0"), 1, 5, 3.5);
        double many = LeaderboardScoring.ratingScore(new BigDecimal("4.8"), 50, 5, 3.5);
        double none = LeaderboardScoring.ratingScore(null, 0, 5, 3.5);

        assertThat(many).isGreaterThan(single);
        assertThat(none).isEqualTo(3.5 / 5);
    }

    @Test
    @DisplayName("nothing completed in the window: not ranked at all")
    void idleProvidersAreNotRanked() {
        List<Scored> ranked = rank(List.of(c(1, 0, 0, 0, 3, 0, "5.0", 40), c(2, 1, 1, 0, 0, 1, null, 0)));

        assertThat(ids(ranked)).containsExactly(2L);
    }

    @Test
    @DisplayName("scores stay between 0 and 1 with the default weights")
    void boundedScores() {
        List<Scored> ranked = rank(List.of(c(1, 40, 20, 20, 0, 13, "5.0", 500), c(2, 1, 1, 0, 30, 1, "1.0", 1)));

        assertThat(ranked).allSatisfy(s -> assertThat(s.score()).isBetween(BigDecimal.ZERO, BigDecimal.ONE));
    }
}
