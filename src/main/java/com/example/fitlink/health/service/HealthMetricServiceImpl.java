package com.example.fitlink.health.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.health.dto.HealthDtos.HealthMetricResponse;
import com.example.fitlink.health.dto.HealthDtos.LogHealthMetricRequest;
import com.example.fitlink.health.model.ActivityLevel;
import com.example.fitlink.health.model.HealthMetric;
import com.example.fitlink.health.repository.HealthMetricRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * US-09a/b. The two things worth understanding here:
 * 1. weight/height are the only required fields - enforced manually below
 *    since DTO records can't validate themselves.
 * 2. BMI is always computed server-side (computeBmi()), never trusted from
 *    the client - this guarantees it's always mathematically consistent
 *    with the weight/height it's displayed alongside.
 */
@Service
@RequiredArgsConstructor
public class HealthMetricServiceImpl implements HealthMetricService {

    private final HealthMetricRepository healthMetricRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public HealthMetricResponse logMetric(Long clientProfileId, LogHealthMetricRequest request) {
        if (request.weightKg() == null || request.heightCm() == null) {
            throw new ConflictException("weightKg and heightCm are required.");
        }

        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found: " + clientProfileId));

        ActivityLevel activityLevel = parseActivityLevel(request.activityLevel());

        HealthMetric metric = healthMetricRepository.save(HealthMetric.builder()
                .client(client)
                .weightKg(request.weightKg())
                .heightCm(request.heightCm())
                .bmi(computeBmi(request.weightKg(), request.heightCm()))
                .fitnessGoal(request.fitnessGoal())
                .activityLevel(activityLevel)
                .medicalInfo(request.medicalInfo())
                .build());

        return toResponse(metric);
    }

    @Override
    public List<HealthMetricResponse> getProgressSeries(Long clientProfileId) {
        return healthMetricRepository.findByClientIdOrderByRecordedAtAsc(clientProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Standard BMI formula: weight(kg) / height(m)^2. heightCm comes in as
     * centimeters and gets converted to meters first (divide by 100).
     * BigDecimal + HALF_UP rounding to 1 decimal place, consistent with how
     * every other money/measurement calculation in this codebase avoids
     * raw double arithmetic for anything that gets displayed to a user.
     */
    private double computeBmi(double weightKg, double heightCm) {
        BigDecimal heightM = BigDecimal.valueOf(heightCm).divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        BigDecimal heightSquared = heightM.multiply(heightM);
        return BigDecimal.valueOf(weightKg)
                .divide(heightSquared, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    // activityLevel is optional, so a null/blank string is fine - only an
    // actually-wrong value (typo, garbage input) should fail.
    private ActivityLevel parseActivityLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ActivityLevel.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new ConflictException("activityLevel must be one of: SEDENTARY, LIGHTLY_ACTIVE, "
                    + "MODERATELY_ACTIVE, VERY_ACTIVE, EXTRA_ACTIVE.");
        }
    }

    private HealthMetricResponse toResponse(HealthMetric m) {
        return new HealthMetricResponse(
                m.getId(),
                m.getWeightKg(),
                m.getHeightCm(),
                m.getBmi(),
                m.getFitnessGoal(),
                m.getActivityLevel() == null ? null : m.getActivityLevel().name(),
                m.getMedicalInfo(),
                m.getRecordedAt()
        );
    }
}
