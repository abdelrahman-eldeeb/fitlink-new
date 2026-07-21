package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.GymRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitGymRatingRequest;

import java.util.List;

public interface GymRatingService {

    /** US-13b — one rating per attended class registration. */
    GymRatingResponse submit(Long classRegistrationId, SubmitGymRatingRequest request);

    List<GymRatingResponse> listForGym(Long gymId);
}
