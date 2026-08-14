package com.example.fitlink.rating.service;

import com.example.fitlink.rating.dto.RatingDtos.MyRatingsResponse;

public interface MyRatingsService {

    /** Every rating this client has already submitted, across all four sources. */
    MyRatingsResponse forClient(Long clientProfileId);
}
