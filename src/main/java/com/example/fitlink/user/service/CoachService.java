package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;

import java.util.List;

public interface CoachService {
    CoachProfileResponse getByCoachProfileId(Long coachProfileId);
    CoachProfileResponse getByUserId(Long userId);
    List<CoachProfileResponse> search(String search, Long specialtyId, boolean onlineOnly);
    List<CoachProfileResponse> listByGym(Long gymId);
    CoachProfileResponse updateSpecialties(Long coachProfileId, UpdateCoachSpecialtiesRequest request);
    CoachProfileResponse updateProfile(Long coachProfileId, UpdateCoachProfileRequest request);
    CoachProfileResponse acknowledgeRejection(Long coachProfileId);
    CoachProfileResponse removeFromGym(Long gymId, Long coachProfileId);
}
