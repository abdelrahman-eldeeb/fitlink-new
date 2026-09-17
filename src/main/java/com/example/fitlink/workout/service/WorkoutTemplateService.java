package com.example.fitlink.workout.service;

import com.example.fitlink.workout.dto.WorkoutDtos.ApplyTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.CreateTemplateRequest;
import com.example.fitlink.workout.dto.WorkoutDtos.TemplateResponse;
import com.example.fitlink.workout.dto.WorkoutDtos.WorkoutPlanResponse;

import java.util.List;

public interface WorkoutTemplateService {

    /** US-07b — coach saves a reusable plan template, not tied to any client. */
    TemplateResponse createTemplate(Long coachProfileId, CreateTemplateRequest request);

    List<TemplateResponse> listForCoach(Long coachProfileId);

    /** US-07b — clones the template's exercises into the plan for one booking
     *  (only while that booking is still upcoming). */
    WorkoutPlanResponse applyTemplateToBooking(Long coachProfileId, Long bookingId, ApplyTemplateRequest request);

    /** Removes one of the coach's own templates; plans already built from it stay. */
    void deleteTemplate(Long coachProfileId, Long templateId);
}
