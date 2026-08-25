package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.NutritionDtos.CreateDietPlanRequestRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietDayResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.ReuseDietPlanRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.SaveOwnDietPlanRequest;

import java.time.LocalDate;
import java.util.List;

public interface ClientDietPlanService {

    /** Every day the client has a plan for, newest first. The caller splits
     *  these into upcoming/completed/unused on the bucket field. */
    List<DietPlanResponse> listPlans(Long clientProfileId);

    /** Everything one chosen day holds, plus whether a coach plan can be asked
     *  for on it. The date-first flow's single read. */
    DietDayResponse getDay(Long clientProfileId, LocalDate planDate);

    /** Create or replace the client's own food log for one day. */
    DietPlanResponse saveOwnPlan(Long clientProfileId, LocalDate planDate, SaveOwnDietPlanRequest request);

    /** Mark a day followed. Only from UPCOMING, and only once the day has come. */
    DietPlanResponse markCompleted(Long clientProfileId, Long planId);

    /** Drop the client's own plan for a day, freeing the day up again. */
    void deleteOwnPlan(Long clientProfileId, Long planId);

    /** Copy an unused day's food onto a free future day. */
    DietPlanResponse reuse(Long clientProfileId, Long planId, ReuseDietPlanRequest request);

    List<DietPlanRequestResponse> listRequests(Long clientProfileId);

    DietPlanRequestResponse requestCoachPlan(Long clientProfileId, CreateDietPlanRequestRequest request);

    void cancelRequest(Long clientProfileId, Long requestId);
}
