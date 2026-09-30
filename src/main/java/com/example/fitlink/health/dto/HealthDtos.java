package com.example.fitlink.health.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class HealthDtos {

    private HealthDtos() {
    }

    /**
     * US-09a — weightKg and heightCm are the only mandatory fields
     * (validated in HealthMetricServiceImpl, not here - records can't
     * enforce "not null" themselves). There is deliberately no bmr field
     * here - the client never sends it, the server always computes it via
     * Mifflin-St Jeor, which also needs the client's age and gender already
     * set on their profile (see HealthMetricServiceImpl).
     * activityLevel is one of ActivityLevel's enum names as a string
     * ("SEDENTARY", "LIGHTLY_ACTIVE", ...); fitnessGoal and medicalInfo
     * are free text.
     */
    public record LogHealthMetricRequest(
            // NEW BEHAVIOUR, deliberate: the service required these to be
            // present and never checked they were plausible, so a negative
            // weight computed and stored a nonsense BMR. The bounds are wide on
            // purpose — they exclude nonsense, not unusual people.
            @NotNull(message = "Enter your weight.")
            @DecimalMin(value = "20.0", message = "Weight must be between 20 and 500 kg.")
            @DecimalMax(value = "500.0", message = "Weight must be between 20 and 500 kg.") Double weightKg,
            @NotNull(message = "Enter your height.")
            @DecimalMin(value = "50.0", message = "Height must be between 50 and 270 cm.")
            @DecimalMax(value = "270.0", message = "Height must be between 50 and 270 cm.") Double heightCm,
            @Size(max = 1000, message = "A fitness goal can be at most 1,000 characters.") String fitnessGoal,
            String activityLevel,
            @Size(max = 2000, message = "Medical information can be at most 2,000 characters.") String medicalInfo
    ) {
    }

    /** US-09b — one point on the progress chart. bmi here IS the
     *  server-computed value, safe to display directly. */
    /** US-09b — one point on the progress chart. bmr here IS the
     *  server-computed value (Mifflin-St Jeor), safe to display directly. */
    public record HealthMetricResponse(
            Long id,
            Double weightKg,
            Double heightCm,
            Integer bmr,
            String fitnessGoal,
            String activityLevel,
            String medicalInfo,
            LocalDateTime recordedAt
    ) {
    }

    /** US-09a — noteType is "INJURY" or "MEDICAL". */
    public record AddHealthNoteRequest(
            @NotBlank(message = "Choose whether this is an injury or a medical note.") String noteType,
            @NotBlank(message = "Describe the note.")
            @Size(max = 2000, message = "A note can be at most 2,000 characters.") String description,
            String pdfAttachment  // optional PDF, base64 or a data URL; validated and stored in R2
    ) {
    }

    public record HealthNoteResponse(
            Long id,
            String noteType,
            String description,
            /** A signed R2 URL that expires in minutes — or, for a note written
             *  before R2, the PDF as bare base64. */
            String pdfAttachment,
            /** null if no PDF was uploaded; PENDING/APPROVED/REJECTED otherwise */
            String pdfStatus,
            String pdfRejection,
            LocalDateTime recordedAt
    ) {
    }

    /** US-57b — a coach's note on one specific HealthMetric entry, only
     *  allowed for a client who currently holds an active package with them. */
    public record AddHealthMetricAnnotationRequest(
            Long coachProfileId,
            String text
    ) {
    }

    public record HealthMetricAnnotationResponse(
            Long id,
            Long healthMetricId,
            Long coachProfileId,
            String coachFullName,
            String text,
            LocalDateTime createdAt
    ) {
    }
}
