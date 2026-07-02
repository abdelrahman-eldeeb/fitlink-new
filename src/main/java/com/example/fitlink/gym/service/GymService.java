package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.*;

import java.util.List;

public interface GymService {
    GymResponse registerGym(RegisterGymRequest request);
    GymResponse getGym(Long gymId);
    GymResponse updateGym(Long gymId, UpdateGymRequest request);
    GymResponse acknowledgeRejection(Long gymId);
    GymResponse getByManagerId(Long managerId);
    List<GymResponse> searchByCity(String city);
}
