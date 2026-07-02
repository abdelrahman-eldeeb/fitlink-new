package com.example.fitlink.user.service;

import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;

import java.util.List;

public interface CoachService {

    /** US-03a — client searches approved coaches by city, specialty, and online availability. */
    List<CoachProfileResponse> search(String city, boolean onlineOnly, Long specialtyId);

    CoachProfileResponse getByCoachProfileId(Long coachProfileId);

    /** Mirrors UserService.getClientProfile() - lets a logged-in coach
     *  resolve their own coachProfileId from the userId login gave them.
     *  Unlike the admin-pending-list workaround, this works for APPROVED
     *  coaches too, not just PENDING ones. */
    CoachProfileResponse getByUserId(Long userId);

    /** Closes the gap that made specialtyId search untestable - nothing
     *  previously let a coach (or admin, on their behalf) set which
     *  specialties they actually offer. */
    CoachProfileResponse updateSpecialties(Long coachProfileId, UpdateCoachSpecialtiesRequest request);

    /** Marks the rejection reason as seen so it's never surfaced again. */
    CoachProfileResponse acknowledgeRejection(Long coachProfileId);
}
