package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.NutritionDtos.CreateDietTemplateRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietTemplateResponse;

import java.util.List;

public interface DietTemplateService {

    List<DietTemplateResponse> listForCoach(Long coachProfileId);

    DietTemplateResponse create(Long coachProfileId, CreateDietTemplateRequest request);

    /** Replaces a template's name, notes and food in one go. */
    DietTemplateResponse update(Long coachProfileId, Long templateId, CreateDietTemplateRequest request);

    void delete(Long coachProfileId, Long templateId);
}
