package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.NutritionDtos.DeclineDietPlanRequestRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.SaveCoachDietPlanRequest;

import java.util.List;

public interface CoachDietPlanService {

    /** The coach's inbox. {@code pendingOnly} is what the badge counts. */
    List<DietPlanRequestResponse> listRequests(Long coachProfileId, boolean pendingOnly);

    /** Plans this coach has written, newest day first. */
    List<DietPlanResponse> listPlans(Long coachProfileId, Long clientProfileId);

    /**
     * Write or rewrite the plan for one client-day. Fulfils an open request for
     * that day if there is one, so answering a request and writing a plan
     * unprompted are the same call.
     */
    DietPlanResponse savePlan(Long coachProfileId, SaveCoachDietPlanRequest request);

    DietPlanRequestResponse decline(Long coachProfileId, Long requestId,
                                    DeclineDietPlanRequestRequest request);
}
