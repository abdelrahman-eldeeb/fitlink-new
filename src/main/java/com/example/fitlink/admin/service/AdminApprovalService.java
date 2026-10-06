package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.RejectRequest;
import com.example.fitlink.admin.dto.AdminDtos.SetGymRevenueShareRequest;
import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;

import java.util.List;

public interface AdminApprovalService {

    List<CoachProfileResponse> listPendingCoaches();

    com.example.fitlink.admin.dto.AdminDtos.CoachNationalIdResponse revealCoachNationalId(Long coachProfileId, Long adminUserId);

    CoachProfileResponse approveCoach(Long coachProfileId);

    CoachProfileResponse rejectCoach(Long coachProfileId, RejectRequest request);

    /** Records the gym/coach revenue split agreed verbally outside the app. */
    CoachProfileResponse setGymRevenueShare(Long coachProfileId, SetGymRevenueShareRequest request);

    List<GymResponse> listPendingGyms();

    GymResponse approveGym(Long gymId);

    GymResponse rejectGym(Long gymId, RejectRequest request);
}
