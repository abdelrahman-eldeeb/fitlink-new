package com.example.fitlink.rating.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Single place that recomputes the two denormalized rating aggregates so
 * coach-session, coach-package, and gym-class ratings can never drift apart
 * when they're supposed to be combined:
 *
 * - Coach average = sessions rated on the coach + packages rated on the coach.
 * - Gym average    = classes at the gym + sessions/packages rated on the
 *   gym's AFFILIATED coaches (independent coaches never contribute to a gym).
 *
 * Rating a gym-affiliated coach's session or package therefore recomputes
 * BOTH aggregates; rating a class recomputes only the gym's.
 */
@Service
@RequiredArgsConstructor
public class RatingAggregateService {

    /** US-14 — one named constant so the bar is a one-line change later. */
    static final BigDecimal TOP_COACH_THRESHOLD = new BigDecimal("4.8");

    private final CoachProfileRepository  coachProfileRepository;
    private final GymRepository           gymRepository;
    private final CoachRatingRepository   coachRatingRepository;
    private final GymRatingRepository     gymRatingRepository;
    private final PackageRatingRepository packageRatingRepository;

    @Transactional
    public void recomputeCoach(Long coachProfileId) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        long sessionCount = coachRatingRepository.countForCoach(coachProfileId);
        long sessionSum   = coachRatingRepository.sumStarsForCoach(coachProfileId);
        long packageCount = packageRatingRepository.countForCoach(coachProfileId);
        long packageSum   = packageRatingRepository.sumStarsForCoach(coachProfileId);

        long totalCount = sessionCount + packageCount;
        long totalSum   = sessionSum + packageSum;

        BigDecimal average = totalCount == 0 ? null
                : BigDecimal.valueOf(totalSum).divide(BigDecimal.valueOf(totalCount), 2, RoundingMode.HALF_UP);

        coach.setAverageRating(average);
        coach.setRatingCount((int) totalCount);
        coach.setIsVerifiedTopCoach(average != null && average.compareTo(TOP_COACH_THRESHOLD) >= 0);
        coachProfileRepository.save(coach);

        if (coach.getAffiliatedGym() != null) {
            recomputeGym(coach.getAffiliatedGym().getId());
        }
    }

    @Transactional
    public void recomputeGym(Long gymId) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        long classCount   = gymRatingRepository.countForGym(gymId);
        long classSum     = gymRatingRepository.sumStarsForGym(gymId);
        long sessionCount = coachRatingRepository.countForGymAffiliatedCoaches(gymId);
        long sessionSum   = coachRatingRepository.sumStarsForGymAffiliatedCoaches(gymId);
        long packageCount = packageRatingRepository.countForGymAffiliatedCoaches(gymId);
        long packageSum   = packageRatingRepository.sumStarsForGymAffiliatedCoaches(gymId);

        long totalCount = classCount + sessionCount + packageCount;
        long totalSum   = classSum + sessionSum + packageSum;

        gym.setAverageRating(totalCount == 0 ? null
                : BigDecimal.valueOf(totalSum).divide(BigDecimal.valueOf(totalCount), 2, RoundingMode.HALF_UP));
        gym.setRatingCount((int) totalCount);
        gymRepository.save(gym);
    }
}
