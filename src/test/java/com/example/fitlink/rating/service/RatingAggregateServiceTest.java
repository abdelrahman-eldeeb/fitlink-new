package com.example.fitlink.rating.service;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * A coach's star average, and the badge that hangs off it.
 *
 * <p>HANDOFF §0.2a 10 — the {@code rating} package is 25 files with no tests,
 * and this class is the one that decides two things a coach can see and argue
 * with: the number on their profile, and whether they get the "verified top
 * coach" badge at 4.8.
 *
 * <p>Two properties worth pinning, neither obvious from reading the method:
 *
 * <ul>
 *   <li><b>Sessions and packages are one pool.</b> The average is over the sum
 *       and count of both, not the mean of two means — which would let three
 *       package ratings outweigh thirty session ratings.</li>
 *   <li><b>The badge boundary is inclusive.</b> Exactly 4.8 earns it. A coach
 *       sitting on the boundary is precisely the one who will notice.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RatingAggregateServiceTest {

    @Mock private CoachProfileRepository coachProfileRepository;
    @Mock private GymRepository gymRepository;
    @Mock private CoachRatingRepository coachRatingRepository;
    @Mock private GymRatingRepository gymRatingRepository;
    @Mock private PackageRatingRepository packageRatingRepository;
    @InjectMocks private RatingAggregateService service;

    /** @param sessions {count, sum} from session ratings; @param packages the same for packages */
    private CoachProfile recompute(long[] sessions, long[] packages) {
        CoachProfile coach = CoachProfile.builder().id(1L).build();
        when(coachProfileRepository.findById(1L)).thenReturn(Optional.of(coach));
        when(coachRatingRepository.countForCoach(1L)).thenReturn(sessions[0]);
        when(coachRatingRepository.sumStarsForCoach(1L)).thenReturn(sessions[1]);
        when(packageRatingRepository.countForCoach(1L)).thenReturn(packages[0]);
        when(packageRatingRepository.sumStarsForCoach(1L)).thenReturn(packages[1]);
        service.recomputeCoach(1L);
        return coach;
    }

    @Nested
    @DisplayName("the average")
    class Average {

        @Test
        @DisplayName("sessions and packages are pooled, not averaged separately")
        void bothSourcesArePooled() {
            // 30 sessions summing 120 (avg 4.0) and 3 packages summing 15 (avg 5.0).
            // Pooled: 135/33 = 4.09. Mean-of-means would be 4.5 and would let three
            // ratings drag thirty.
            CoachProfile coach = recompute(new long[]{30, 120}, new long[]{3, 15});

            assertThat(coach.getAverageRating()).isEqualByComparingTo("4.09");
            assertThat(coach.getRatingCount()).isEqualTo(33);
        }

        @Test
        @DisplayName("a coach with no ratings has no average, rather than a zero")
        void noRatingsIsNullNotZero() {
            CoachProfile coach = recompute(new long[]{0, 0}, new long[]{0, 0});

            assertThat(coach.getAverageRating())
                    .as("zero would sort them below a genuinely bad coach and read as 0 stars")
                    .isNull();
            assertThat(coach.getRatingCount()).isZero();
            assertThat(coach.getIsVerifiedTopCoach()).isFalse();
        }

        @Test
        @DisplayName("the average is rounded half-up to two places")
        void roundsHalfUpToTwoPlaces() {
            // 3 ratings summing 14 -> 4.6666...
            assertThat(recompute(new long[]{3, 14}, new long[]{0, 0}).getAverageRating())
                    .isEqualByComparingTo("4.67");
        }
    }

    @Nested
    @DisplayName("the top-coach badge")
    class Badge {

        @Test
        @DisplayName("exactly 4.8 earns it — the boundary is inclusive")
        void boundaryIsInclusive() {
            // 5 ratings summing 24 -> exactly 4.80
            CoachProfile coach = recompute(new long[]{5, 24}, new long[]{0, 0});

            assertThat(coach.getAverageRating()).isEqualByComparingTo("4.80");
            assertThat(coach.getIsVerifiedTopCoach())
                    .as("the coach sitting exactly on the bar is the one who will notice")
                    .isTrue();
        }

        @Test
        @DisplayName("just below the bar does not")
        void justBelowMissesOut() {
            // 5 ratings summing 23 -> 4.60
            assertThat(recompute(new long[]{5, 23}, new long[]{0, 0}).getIsVerifiedTopCoach()).isFalse();
        }

        @Test
        @DisplayName("a perfect record earns it")
        void perfectScoreQualifies() {
            assertThat(recompute(new long[]{4, 20}, new long[]{0, 0}).getIsVerifiedTopCoach()).isTrue();
        }
    }

    @Nested
    @DisplayName("a gym's average")
    class GymAverage {

        @Test
        @DisplayName("pools classes, its coaches' sessions and their packages")
        void poolsAllThreeSources() {
            Gym gym = Gym.builder().id(9L).build();
            when(gymRepository.findById(9L)).thenReturn(Optional.of(gym));
            when(gymRatingRepository.countForGym(9L)).thenReturn(2L);
            when(gymRatingRepository.sumStarsForGym(9L)).thenReturn(10L);
            when(coachRatingRepository.countForGymAffiliatedCoaches(9L)).thenReturn(2L);
            when(coachRatingRepository.sumStarsForGymAffiliatedCoaches(9L)).thenReturn(8L);
            when(packageRatingRepository.countForGymAffiliatedCoaches(9L)).thenReturn(1L);
            when(packageRatingRepository.sumStarsForGymAffiliatedCoaches(9L)).thenReturn(3L);

            service.recomputeGym(9L);

            // (10 + 8 + 3) / 5 = 4.20
            assertThat(gym.getAverageRating()).isEqualByComparingTo("4.20");
            assertThat(gym.getRatingCount()).isEqualTo(5);
        }

        @Test
        @DisplayName("a gym nobody has rated has no average either")
        void unratedGymIsNull() {
            Gym gym = Gym.builder().id(9L).build();
            when(gymRepository.findById(9L)).thenReturn(Optional.of(gym));

            service.recomputeGym(9L);

            assertThat(gym.getAverageRating()).isNull();
            assertThat(gym.getRatingCount()).isZero();
        }
    }
}
