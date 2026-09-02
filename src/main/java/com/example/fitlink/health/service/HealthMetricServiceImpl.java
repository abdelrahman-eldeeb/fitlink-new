package com.example.fitlink.health.service;

import com.example.fitlink.common.exception.BadRequestException;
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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * US-09a/b. Three things worth understanding here:
 * 1. weight/height are the only required fields on the request itself -
 *    enforced manually below since DTO records can't validate themselves.
 * 2. BMR is always computed server-side (computeBmr()) via the Mifflin-St
 *    Jeor equation, never trusted from the client.
 * 3. Unlike weight/height, age and gender DON'T come from this request at
 *    all - age is derived from User.dateOfBirth and gender from
 *    ClientProfile.gender. Both must already be set on the profile (via
 *    UserController/profile endpoints) before a metric can be logged, or
 *    this throws a clear error instead of silently computing a wrong BMR.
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
            throw new BadRequestException("weightKg and heightCm are required.");
        }

        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found: " + clientProfileId));

        // Once per day — the DB also has a unique index as backup, but
        // checking here gives a clean error message, not a SQL violation.
        boolean alreadyLoggedToday = healthMetricRepository
                .existsByClientIdAndRecordedAtDate(clientProfileId, java.time.LocalDate.now());
        if (alreadyLoggedToday) {
            throw new ConflictException("You have already logged a health metric today. Try again tomorrow.");
        }

        // client.getUser() is a lazy @OneToOne, but this method is
        // @Transactional so the session is still open when we read
        // dateOfBirth - this isn't a .getId()-only access, it needs the
        // proxy fully initialized.
        LocalDate dateOfBirth = client.getUser().getDateOfBirth();
        if (dateOfBirth == null) {
            throw new ConflictException(
                    "Date of birth must be set on your profile before logging a health metric " +
                    "(BMR requires age) - update it via PATCH /api/users/{userId}/profile first.");
        }

        String gender = client.getGender();
        if (gender == null || gender.isBlank()) {
            throw new ConflictException(
                    "Gender must be set on your client profile before logging a health metric " +
                    "(BMR requires gender) - update it via PATCH /api/users/{userId}/client-profile first.");
        }

        double age = computeAge(dateOfBirth);
        int bmr = computeBmr(request.weightKg(), request.heightCm(), age, gender);

        ActivityLevel activityLevel = parseActivityLevel(request.activityLevel());

        HealthMetric metric = healthMetricRepository.save(HealthMetric.builder()
                .client(client)
                .weightKg(request.weightKg())
                .heightCm(request.heightCm())
                .bmr(bmr)
                .fitnessGoal(request.fitnessGoal())
                .activityLevel(activityLevel)
                .medicalInfo(request.medicalInfo())
                .build());

        return toResponse(metric);
    }

    @Override
    @Transactional(readOnly = true)
    public List<HealthMetricResponse> getProgressSeries(Long clientProfileId) {
        return healthMetricRepository.findByClientIdOrderByRecordedAtAsc(clientProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Age in fractional years - days since birth divided by 365.25, not
     *  just whole calendar years, so the BMR matches the Mifflin-St Jeor
     *  formula's expected precision (e.g. 20.8 years, not rounded to 20 or 21). */
    private double computeAge(LocalDate dateOfBirth) {
        long daysSinceBirth = ChronoUnit.DAYS.between(dateOfBirth, LocalDate.now());
        return daysSinceBirth / 365.25;
    }

    /**
     * Mifflin-St Jeor equation:
     *   Men:   BMR = (10 × weight_kg) + (6.25 × height_cm) − (5 × age) + 5
     *   Women: BMR = (10 × weight_kg) + (6.25 × height_cm) − (5 × age) − 161
     * BigDecimal + HALF_UP rounding to a whole kcal value, consistent with
     * how every other measurement calculation in this codebase avoids raw
     * double arithmetic for anything displayed to a user.
     */
    private int computeBmr(double weightKg, double heightCm, double age, String gender) {
        BigDecimal base = BigDecimal.valueOf(10).multiply(BigDecimal.valueOf(weightKg))
                .add(BigDecimal.valueOf(6.25).multiply(BigDecimal.valueOf(heightCm)))
                .subtract(BigDecimal.valueOf(5).multiply(BigDecimal.valueOf(age)));

        BigDecimal bmr;
        if (gender.equalsIgnoreCase("male")) {
            bmr = base.add(BigDecimal.valueOf(5));
        } else if (gender.equalsIgnoreCase("female")) {
            bmr = base.subtract(BigDecimal.valueOf(161));
        } else {
            throw new ConflictException("Gender must be 'male' or 'female' to compute BMR - "
                    + "update your client profile with a recognized value first.");
        }

        return bmr.setScale(0, RoundingMode.HALF_UP).intValue();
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
            throw new BadRequestException("activityLevel must be one of: SEDENTARY, LIGHTLY_ACTIVE, "
                    + "MODERATELY_ACTIVE, VERY_ACTIVE, EXTRA_ACTIVE.");
        }
    }

    private HealthMetricResponse toResponse(HealthMetric m) {
        return new HealthMetricResponse(
                m.getId(),
                m.getWeightKg(),
                m.getHeightCm(),
                m.getBmr(),
                m.getFitnessGoal(),
                m.getActivityLevel() == null ? null : m.getActivityLevel().name(),
                m.getMedicalInfo(),
                m.getRecordedAt()
        );
    }
}
