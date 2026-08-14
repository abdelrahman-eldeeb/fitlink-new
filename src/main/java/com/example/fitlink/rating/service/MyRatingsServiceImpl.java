package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.MyRatingsResponse;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The client's own ratings, read back.
 *
 * A completed session, class, package or membership card shows the stars the
 * client gave it rather than offering the input again, and only the server can
 * answer that: the rating popup's localStorage set is per-device, holds ids
 * rather than star values, and marks a skipped item "rated" too. One call
 * covers all four card surfaces, since a client looking at My Bookings usually
 * has a handful of rows and four round trips would be three too many.
 */
@Service
@RequiredArgsConstructor
public class MyRatingsServiceImpl implements MyRatingsService {

    private final CoachRatingRepository   coachRatingRepository;
    private final GymRatingRepository     gymRatingRepository;
    private final PackageRatingRepository packageRatingRepository;

    /**
     * Note on the two "reviewed" lists: they cover the coach and gym caps only.
     *
     * Package and membership reviews are written unconditionally today —
     * PackageRating has no cap query at all, and submitForMembership skips the
     * gym one — so a card for either always keeps its prose and never needs to
     * hide the box. A membership review does still land in gym_ratings, which
     * means it spends the gym's one review for the *class* cards, and that
     * asymmetry is why this is documented rather than assumed.
     */
    @Override
    @Transactional(readOnly = true)
    public MyRatingsResponse forClient(Long clientProfileId) {
        return new MyRatingsResponse(
                toStarMap(coachRatingRepository.findBookingStarsForClient(clientProfileId)),
                toStarMap(gymRatingRepository.findClassStarsForClient(clientProfileId)),
                toStarMap(packageRatingRepository.findPackageStarsForClient(clientProfileId)),
                toStarMap(gymRatingRepository.findMembershipStarsForClient(clientProfileId)),
                coachRatingRepository.findReviewedCoachIdsForClient(clientProfileId),
                gymRatingRepository.findReviewedGymIdsForClient(clientProfileId));
    }

    /** (id, stars) tuples from JPQL. Stars are stored as a Short — widened here
     *  so the JSON matches every other stars field the frontend already reads. */
    private Map<Long, Integer> toStarMap(List<Object[]> rows) {
        Map<Long, Integer> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
        }
        return map;
    }
}
