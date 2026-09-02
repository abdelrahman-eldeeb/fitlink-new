package com.example.fitlink.health.service;

import jakarta.validation.Valid;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.health.dto.HealthDtos.AddHealthMetricAnnotationRequest;
import com.example.fitlink.health.dto.HealthDtos.HealthMetricAnnotationResponse;
import com.example.fitlink.health.model.HealthMetric;
import com.example.fitlink.health.model.HealthMetricAnnotation;
import com.example.fitlink.health.repository.HealthMetricAnnotationRepository;
import com.example.fitlink.health.repository.HealthMetricRepository;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-57b — a coach can only annotate a health metric entry belonging to a
 *  client who currently holds an active package with them (reuses
 *  ClientPackageService.hasActivePackageWithCoach, the same "packaged
 *  client" gate purchase() itself enforces). */
@Service
@RequiredArgsConstructor
class HealthMetricAnnotationServiceImpl implements HealthMetricAnnotationService {

    private final HealthMetricAnnotationRepository healthMetricAnnotationRepository;
    private final HealthMetricRepository healthMetricRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClientPackageService clientPackageService;

    @Override
    @Transactional
    public HealthMetricAnnotationResponse addAnnotation(Long healthMetricId, AddHealthMetricAnnotationRequest request) {
        HealthMetric metric = healthMetricRepository.findById(healthMetricId)
                .orElseThrow(() -> new ResourceNotFoundException("Health metric not found: " + healthMetricId));
        CoachProfile coach = coachProfileRepository.findById(request.coachProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + request.coachProfileId()));

        if (!clientPackageService.hasActivePackageWithCoach(metric.getClient().getId(), coach.getId())) {
            throw new ConflictException(
                    "You can only annotate health entries for clients who hold an active package with you.");
        }

        HealthMetricAnnotation annotation = healthMetricAnnotationRepository.save(HealthMetricAnnotation.builder()
                .healthMetric(metric)
                .coach(coach)
                .text(request.text())
                .build());
        return toResponse(annotation);
    }

    @Override
    @Transactional(readOnly = true)
    public List<HealthMetricAnnotationResponse> listForMetric(Long healthMetricId) {
        return healthMetricAnnotationRepository.findByHealthMetricIdOrderByCreatedAtDesc(healthMetricId).stream()
                .map(this::toResponse)
                .toList();
    }

    private HealthMetricAnnotationResponse toResponse(HealthMetricAnnotation a) {
        return new HealthMetricAnnotationResponse(
                a.getId(),
                a.getHealthMetric().getId(),
                a.getCoach().getId(),
                a.getCoach().getUser().getFullName(),
                a.getText(),
                a.getCreatedAt()
        );
    }
}

@RestController
@RequiredArgsConstructor
class HealthMetricAnnotationController {

    private final HealthMetricAnnotationService healthMetricAnnotationService;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    /**
     * The service checks only that the named coach holds an active package with
     * the metric's client — a relationship, not an identity. The metric is
     * visible to that client as well, so a client could write an annotation
     * attributed to their own coach, on their own health record. The author now
     * comes from the session.
     */
    @PostMapping("/api/health-metrics/{healthMetricId}/annotations")
    public ResponseEntity<HealthMetricAnnotationResponse> addAnnotation(
            @PathVariable Long healthMetricId, @Valid @RequestBody AddHealthMetricAnnotationRequest request) {
        Long coach = sessionOwnership.requireOwnCoachProfile(request.coachProfileId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(healthMetricAnnotationService.addAnnotation(healthMetricId,
                        new AddHealthMetricAnnotationRequest(coach, request.text())));
    }

    @GetMapping("/api/health-metrics/{healthMetricId}/annotations")
    public ResponseEntity<List<HealthMetricAnnotationResponse>> listForMetric(@PathVariable Long healthMetricId) {
        return ResponseEntity.ok(healthMetricAnnotationService.listForMetric(healthMetricId));
    }
}
