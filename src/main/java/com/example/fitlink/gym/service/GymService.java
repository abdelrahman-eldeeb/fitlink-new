package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.dto.GymDtos.RegisterGymRequest;

import java.util.List;

public interface GymService {

    /** US-01c — creates the manager User and the Gym business entity together. */
    GymResponse registerGym(RegisterGymRequest request);

    GymResponse getGym(Long gymId);

    /** US-03a — client discovery by city, approved gyms only. */
    List<GymResponse> searchByCity(String city);
}
