package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;

import java.util.List;

public interface CoachService {

    /** US-03a — client searches approved coaches by city, specialty, and online availability. */
    List<CoachProfileResponse> search(String city, boolean onlineOnly, Long specialtyId);

    CoachProfileResponse getByCoachProfileId(Long coachProfileId);
}
