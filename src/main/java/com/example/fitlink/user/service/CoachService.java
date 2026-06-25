package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;

import java.util.List;

public interface CoachService {

    /** US-03a — client searches approved coaches by city, specialty, and online availability. */
    List<CoachProfileResponse> search(String city, boolean onlineOnly, Long specialtyId);

    CoachProfileResponse getByCoachProfileId(Long coachProfileId);

    /** Closes the gap that made specialtyId search untestable - nothing
     *  previously let a coach (or admin, on their behalf) set which
     *  specialties they actually offer. */
    CoachProfileResponse updateSpecialties(Long coachProfileId, UpdateCoachSpecialtiesRequest request);
}
