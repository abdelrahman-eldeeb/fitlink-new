package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/** US-58a/US-58b — a coach's own cancellation-penalty balance/strikes, and
 *  the admin-facing list of coaches auto-flagged after crossing the strike
 *  threshold. Kept separate from the existing (heavily-shared)
 *  CoachProfileResponse rather than growing that DTO further. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class CoachCancellationStatusServiceImpl {

    private final CoachProfileRepository coachProfileRepository;

    @Transactional(readOnly = true)
    CoachCancellationStatusResponse getStatus(Long coachProfileId) {
        return toResponse(findCoach(coachProfileId));
    }

    @Transactional(readOnly = true)
    List<FlaggedCoachResponse> listFlagged() {
        return coachProfileRepository.findByFlaggedForReviewTrue().stream()
                .map(c -> new FlaggedCoachResponse(
                        c.getId(), c.getUser().getFullName(), c.getCancellationStrikes(), c.getCreditBalance()))
                .toList();
    }

    private CoachProfile findCoach(Long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
    }

    private CoachCancellationStatusResponse toResponse(CoachProfile c) {
        return new CoachCancellationStatusResponse(
                c.getCreditBalance(), c.getCancellationStrikes(), c.getFlaggedForReview());
    }
}

record CoachCancellationStatusResponse(
        BigDecimal creditBalance, Integer cancellationStrikes, Boolean flaggedForReview
) {}

record FlaggedCoachResponse(
        Long coachProfileId, String fullName, Integer cancellationStrikes, BigDecimal creditBalance
) {}

@RestController
@RequiredArgsConstructor
class CoachCancellationStatusController {

    private final CoachCancellationStatusServiceImpl service;

    @GetMapping("/api/coaches/{coachProfileId}/cancellation-status")
    public ResponseEntity<CoachCancellationStatusResponse> getStatus(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(service.getStatus(coachProfileId));
    }

    @GetMapping("/api/admin/coaches/flagged")
    public ResponseEntity<List<FlaggedCoachResponse>> listFlagged() {
        return ResponseEntity.ok(service.listFlagged());
    }
}
