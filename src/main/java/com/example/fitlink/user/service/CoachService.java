package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;

import java.util.List;

public interface CoachService {

    CoachProfileResponse getByCoachProfileId(Long coachProfileId);

    CoachProfileResponse getByUserId(Long userId);

    /** Case-insensitive partial match on name OR city. */
    List<CoachProfileResponse> search(String search, Long specialtyId, boolean onlineOnly);

    CoachProfileResponse updateSpecialties(Long coachProfileId, UpdateCoachSpecialtiesRequest request);
}
