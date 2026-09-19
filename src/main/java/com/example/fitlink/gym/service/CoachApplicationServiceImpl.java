package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.gym.dto.GymDtos.CoachApplicationResponse;
import com.example.fitlink.gym.dto.GymDtos.ReviewApplicationRequest;
import com.example.fitlink.gym.model.ApplicationStatus;
import com.example.fitlink.gym.model.CoachApplication;
import com.example.fitlink.gym.model.GymPosition;
import com.example.fitlink.gym.model.PositionStatus;
import com.example.fitlink.gym.repository.CoachApplicationRepository;
import com.example.fitlink.gym.repository.GymPositionRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * US-03b (apply) and US-03c (review).
 *
 * Rejected applications are DELETED (not just marked REJECTED) and the
 * coach gets a notification - there is no "rejected applications" history
 * kept anywhere. That's a deliberate product decision made here, trading
 * away an audit trail for a cleaner "my open applications" list.
 *
 * Accepting one application checks whether the position's requiredCount
 * has now been met (supports gyms needing multiple coaches for one
 * posting, e.g. "4 S&C trainers"). Only once the LAST required slot is
 * filled does the position close and every remaining PENDING application
 * for it get deleted + notified - earlier accepts leave the position open
 * and other pending applications untouched.
 */
@Service
@RequiredArgsConstructor
public class CoachApplicationServiceImpl implements CoachApplicationService {

    private final CoachApplicationRepository coachApplicationRepository;
    private final GymPositionRepository gymPositionRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public CoachApplicationResponse apply(Long gymPositionId, Long coachProfileId) {
        GymPosition position = gymPositionRepository.findById(gymPositionId)
                .orElseThrow(() -> new ResourceNotFoundException("Position not found: " + gymPositionId));
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));

        CoachApplication application = coachApplicationRepository.save(CoachApplication.builder()
                .gymPosition(position)
                .coach(coach)
                .status(ApplicationStatus.PENDING)
                .build());

        return toResponse(application);
    }

    @Override
    @Transactional
    public CoachApplicationResponse review(Long applicationId, ReviewApplicationRequest request) {
        CoachApplication application = coachApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found: " + applicationId));

        ApplicationStatus decision;
        try {
            decision = ApplicationStatus.valueOf(request.decision());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Decision must be ACCEPTED or REJECTED.");
        }
        if (decision != ApplicationStatus.ACCEPTED && decision != ApplicationStatus.REJECTED) {
            throw new BadRequestException("Decision must be ACCEPTED or REJECTED.");
        }
        // A WITHDRAWN one (its gym was suspended, phase_bj) cannot be reviewed.
        // Reinstating the gym makes it PENDING again where that still makes
        // sense (phase_bm); one it did not give back is over.
        if (application.getStatus() == ApplicationStatus.WITHDRAWN) {
            throw new ConflictException("This application was withdrawn when the gym was suspended.");
        }

        return decision == ApplicationStatus.ACCEPTED
                ? handleAccepted(application)
                : handleRejected(application);
    }

    private CoachApplicationResponse handleAccepted(CoachApplication application) {
        GymPosition position = application.getGymPosition();
        CoachProfile coach = application.getCoach();

        // Build the response BEFORE anything below mutates/deletes rows,
        // since this application itself is kept (only OTHER pending ones
        // might get deleted further down).
        application.setStatus(ApplicationStatus.ACCEPTED);
        application.setRespondedAt(LocalDateTime.now());
        coachApplicationRepository.save(application);
        CoachApplicationResponse response = toResponse(application);

        // The hiring side-effect: link the coach to the gym. This is the
        // only place in the codebase that ever sets affiliatedGym.
        coach.setAffiliatedGym(position.getGym());
        coach.setIsIndependent(false);
        coachProfileRepository.save(coach);

        // Has the gym now got everyone it needs for this position? (e.g.
        // 1 of 4 S&C trainers accepted -> count=1, requiredCount=4 -> NOT
        // filled yet, so we stop here and leave other applicants pending.)
        long acceptedCount = coachApplicationRepository
                .countByGymPositionIdAndStatus(position.getId(), ApplicationStatus.ACCEPTED);

        if (acceptedCount >= position.getRequiredCount()) {
            position.setStatus(PositionStatus.CLOSED);
            gymPositionRepository.save(position);

            // Every other coach still waiting on this now-filled position
            // gets rejected automatically - delete + notify, same as an
            // explicit gym rejection, just with a different message.
            List<CoachApplication> stillPending = coachApplicationRepository
                    .findByGymPositionIdAndStatus(position.getId(), ApplicationStatus.PENDING);

            for (CoachApplication other : stillPending) {
                notificationService.notify(
                        other.getCoach().getUser().getId(),
                        "Application update",
                        "The position '" + position.getTitle() + "' at "
                                + position.getGym().getBusinessName() + " has been filled."
                ,
                "hiring.positionFilled", java.util.Map.of("position", String.valueOf(position.getTitle()), "gym", String.valueOf(position.getGym().getBusinessName())));
                coachApplicationRepository.delete(other);
            }
        }

        return response;
    }

    private CoachApplicationResponse handleRejected(CoachApplication application) {
        CoachApplicationResponse response = toResponse(application);

        notificationService.notify(
                application.getCoach().getUser().getId(),
                "Application update",
                "Your application for '" + application.getGymPosition().getTitle() + "' at "
                        + application.getGymPosition().getGym().getBusinessName() + " has been rejected."
        ,
                "hiring.applicationUpdated", java.util.Map.of("position", String.valueOf(application.getGymPosition().getTitle()), "gym", String.valueOf(application.getGymPosition().getGym().getBusinessName())));

        // Delete rather than mark REJECTED - per design, rejected
        // applications leave no trace, only a notification to the coach.
        coachApplicationRepository.delete(application);

        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachApplicationResponse> listForPosition(Long gymPositionId) {
        return coachApplicationRepository.findByGymPositionId(gymPositionId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachApplicationResponse> listForCoach(Long coachProfileId) {
        return coachApplicationRepository.findByCoachId(coachProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    private CoachApplicationResponse toResponse(CoachApplication application) {
        return new CoachApplicationResponse(
                application.getId(),
                application.getGymPosition().getId(),
                application.getCoach().getId(),
                application.getCoach().getUser().getFullName(),
                application.getCoach().getUser().getPhoneNumber(),
                application.getStatus().name()
        );
    }
}
