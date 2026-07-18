package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;
import com.example.fitlink.gym.dto.GymDtos.UpdateGymRequest;

import java.util.List;

public interface GymService {

    GymResponse registerGym(RegisterGymRequest request);

    GymResponse getGym(Long gymId);

    GymResponse getByManagerUserId(Long userId);

    /** Case-insensitive partial match on gym name OR city. */
    List<GymResponse> search(String search);

    GymResponse updateGym(Long gymId, UpdateGymRequest request);

    GymResponse acknowledgeRejection(Long gymId);
}
