package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.PackageRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitPackageRatingRequest;

import java.util.List;

public interface PackageRatingService {

    /** One rating per ended (exhausted/expired) client package. Always counts
     *  toward the coach; also toward the gym if the coach is gym-affiliated. */
    PackageRatingResponse submit(Long clientPackageId, SubmitPackageRatingRequest request);

    List<PackageRatingResponse> listForCoach(Long coachProfileId);
}
