package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.CoachRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitCoachRatingRequest;

import java.util.List;

public interface CoachRatingService {

    /** US-13a — one rating per completed booking. */
    CoachRatingResponse submit(Long bookingId, SubmitCoachRatingRequest request);

    List<CoachRatingResponse> listForCoach(Long coachProfileId);
}
