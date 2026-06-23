package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.CoachApplicationResponse;
import com.example.fitlink.gym.dto.GymDtos.ReviewApplicationRequest;

import java.util.List;

public interface CoachApplicationService {

    /** US-03b — coach applies to an open position. */
    CoachApplicationResponse apply(Long gymPositionId, Long coachProfileId);

    /** US-03c — gym accepts or rejects; accepting sets CoachProfile.affiliatedGym. */
    CoachApplicationResponse review(Long applicationId, ReviewApplicationRequest request);

    List<CoachApplicationResponse> listForPosition(Long gymPositionId);

    List<CoachApplicationResponse> listForCoach(Long coachProfileId);
}
