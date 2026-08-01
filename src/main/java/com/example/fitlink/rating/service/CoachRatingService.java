package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.CoachRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.ReviewEligibilityResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitCoachRatingRequest;

import java.util.List;

public interface CoachRatingService {

    /** US-13a — one rating per completed booking. */
    CoachRatingResponse submit(Long bookingId, SubmitCoachRatingRequest request);

    List<CoachRatingResponse> listForCoach(Long coachProfileId);

    /** Whether this client still has their one written review left for the
     *  given coach and/or gym. A null target reports true (nothing to block). */
    ReviewEligibilityResponse reviewEligibility(Long clientProfileId, Long coachProfileId, Long gymId);
}
