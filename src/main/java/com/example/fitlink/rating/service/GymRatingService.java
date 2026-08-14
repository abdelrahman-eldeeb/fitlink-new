package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.GymRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitGymRatingRequest;

import java.util.List;

public interface GymRatingService {

    /** US-13b — one rating per attended class registration. */
    GymRatingResponse submit(Long classRegistrationId, SubmitGymRatingRequest request);

    /** One rating per membership, once it has run out. Lands in the same gym
     *  average an attended class does. */
    GymRatingResponse submitForMembership(Long clientMembershipId, SubmitGymRatingRequest request);

    List<GymRatingResponse> listForGym(Long gymId);
}
