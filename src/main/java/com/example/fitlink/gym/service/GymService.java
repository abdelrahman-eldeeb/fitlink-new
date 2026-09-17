package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.GymDirectoryEntry;
import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;
import com.example.fitlink.gym.dto.GymDtos.UpdateGymRequest;

import java.util.List;

public interface GymService {

    GymResponse registerGym(RegisterGymRequest request);

    GymResponse getGym(Long gymId);

    GymResponse getByManagerUserId(Long userId);

    /** Prefix match on gym name; city and classTypeId are independent Refine filters. */
    List<GymResponse> search(String search, String city, Long classTypeId);

    /** Approved gyms as id, name and city only — the public read behind coach sign-up. */
    List<GymDirectoryEntry> directory(String search);

    GymResponse updateGym(Long gymId, UpdateGymRequest request);

    GymResponse acknowledgeRejection(Long gymId);
}
