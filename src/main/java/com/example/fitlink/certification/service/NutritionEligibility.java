package com.example.fitlink.certification.service;

import com.example.fitlink.certification.model.CoachCertification;
import com.example.fitlink.certification.repository.CoachCertificationRepository;
import com.example.fitlink.common.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

/**
 * Whether a coach is cleared to write diet plans.
 *
 * The answer is never stored on the coach — it is read off their
 * certifications every time, so an admin approving (or later rejecting) the
 * document is the only thing that has to happen for the capability to turn on
 * or off. A cached boolean on coach_profiles would have to be kept in step with
 * every review decision, and the one time it drifted a coach would be writing
 * nutrition advice on a revoked certificate.
 *
 * Selling is gated separately from writing: {@code requireApproved} guards
 * package creation and every plan write, but a package already sold keeps
 * working — see phase_aa_nutrition_diet_plans.sql.
 */
@Service
@RequiredArgsConstructor
public class NutritionEligibility {

    public static final String NUTRITION = "NUTRITION";

    private final CoachCertificationRepository certRepository;

    @Transactional(readOnly = true)
    public boolean canApplyDietPlans(Long coachProfileId) {
        return certRepository.existsApprovedOfKind(coachProfileId, NUTRITION);
    }

    /**
     * @param action phrased to complete "…before you can {action}", e.g.
     *               "sell packages that include a diet plan".
     */
    @Transactional(readOnly = true)
    public void requireApproved(Long coachProfileId, String action) {
        if (!canApplyDietPlans(coachProfileId)) {
            throw new ConflictException(
                    "An admin has to approve your nutrition certification before you can " + action + ".");
        }
    }

    /**
     * The coach's own view of where they stand, so the UI can say "waiting on
     * admin" or show the rejection reason instead of a bare disabled control.
     */
    @Transactional(readOnly = true)
    public NutritionEligibilityResponse status(Long coachProfileId) {
        List<CoachCertification> certs = certRepository.findByCoachIdAndKind(coachProfileId, NUTRITION);
        boolean approved = certs.stream().anyMatch(c -> "APPROVED".equals(c.getStatus()));
        boolean pending = certs.stream().anyMatch(c -> "PENDING".equals(c.getStatus()));

        // Only worth surfacing when nothing else is outstanding: a coach with an
        // approved or in-review certificate does not need to be shown why an
        // older upload was turned down.
        String rejectionReason = (approved || pending) ? null : certs.stream()
                .filter(c -> "REJECTED".equals(c.getStatus()))
                .max(Comparator.comparing(CoachCertification::getUploadedAt))
                .map(CoachCertification::getRejectionReason)
                .orElse(null);

        return new NutritionEligibilityResponse(approved, pending, rejectionReason, certs.isEmpty());
    }
}

/**
 * @param submitted whether the coach has uploaded a nutrition certificate at
 *                  all — distinguishes "not started" from "turned down", which
 *                  read very differently on the profile screen.
 */
record NutritionEligibilityResponse(
        boolean canApplyDietPlans,
        boolean pendingReview,
        String rejectionReason,
        boolean neverSubmitted
) {}

@RestController
@RequiredArgsConstructor
class NutritionEligibilityController {

    private final NutritionEligibility nutritionEligibility;

    /** Read by the coach's own screens and by the client's diet page, which
     *  needs to know whether asking this coach for a plan is possible at all. */
    @GetMapping("/api/coaches/{coachProfileId}/nutrition-eligibility")
    public ResponseEntity<NutritionEligibilityResponse> status(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(nutritionEligibility.status(coachProfileId));
    }
}
