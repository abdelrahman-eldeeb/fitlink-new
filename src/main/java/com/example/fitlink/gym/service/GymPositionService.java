package com.example.fitlink.gym.service;

import com.example.fitlink.gym.dto.GymDtos.CreateGymPositionRequest;
import com.example.fitlink.gym.dto.GymDtos.GymPositionResponse;

import java.util.List;

public interface GymPositionService {

    /** US-03c — gym posts an open coaching role. */
    GymPositionResponse createPosition(Long gymId, CreateGymPositionRequest request);

    /** US-03b — coach searches open positions by gym city and/or specialty,
     *  either argument may be null to skip that filter. */
    List<GymPositionResponse> searchOpenPositions(String city, Long specialtyId,
            java.math.BigDecimal minGymRating);

    /** US-03c — gym manages its own posted positions. */
    List<GymPositionResponse> listForGym(Long gymId);

    void closePosition(Long positionId);
}
