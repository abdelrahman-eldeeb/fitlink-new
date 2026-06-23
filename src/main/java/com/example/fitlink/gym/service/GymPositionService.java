package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.CreateGymPositionRequest;
import com.example.fitlink.gym.dto.GymDtos.GymPositionResponse;

import java.util.List;

public interface GymPositionService {

    /** US-03c — gym posts an open coaching role. */
    GymPositionResponse createPosition(Long gymId, CreateGymPositionRequest request);

    /** US-03b — coach browses all currently open positions across all gyms. */
    List<GymPositionResponse> listOpenPositions();

    /** US-03c — gym manages its own posted positions. */
    List<GymPositionResponse> listForGym(Long gymId);

    void closePosition(Long positionId);
}
