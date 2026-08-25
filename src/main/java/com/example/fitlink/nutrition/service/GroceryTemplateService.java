package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.GroceryDtos.CreateGroceryTemplateRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryTemplateResponse;

import java.util.List;

public interface GroceryTemplateService {

    List<GroceryTemplateResponse> listForCoach(Long coachProfileId);

    GroceryTemplateResponse create(Long coachProfileId, CreateGroceryTemplateRequest request);

    GroceryTemplateResponse update(Long coachProfileId, Long templateId,
                                   CreateGroceryTemplateRequest request);

    void delete(Long coachProfileId, Long templateId);
}
