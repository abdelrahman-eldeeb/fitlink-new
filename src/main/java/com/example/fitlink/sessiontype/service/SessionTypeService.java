package com.example.fitlink.sessiontype.service;

import com.example.fitlink.sessiontype.dto.SessionTypeDtos.*;
import java.util.List;

public interface SessionTypeService {
    List<SessionTypeResponse> listByCategory(String category);
    SessionTypeResponse create(CreateSessionTypeRequest request);
    List<PricingResponse> getCoachPricing(Long coachProfileId);
    List<PricingResponse> setCoachPricing(Long coachProfileId, SetPricingRequest request);
    List<PricingResponse> getGymPricing(Long gymId);
    List<PricingResponse> setGymPricing(Long gymId, SetPricingRequest request);
}
