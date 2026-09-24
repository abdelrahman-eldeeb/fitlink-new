package com.example.fitlink.rating.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.rating.dto.RatingDtos.GymRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitGymRatingRequest;
import com.example.fitlink.rating.model.CoachRating;
import com.example.fitlink.rating.model.GymRating;
import com.example.fitlink.rating.model.ModerationStatus;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** US-13b — submitting a rating also recomputes the gym's denormalized average
 *  (which also blends in its affiliated coaches' session/package ratings —
 *  see RatingAggregateService). */
@Service
@RequiredArgsConstructor
public class GymRatingServiceImpl implements GymRatingService {

    private final GymRatingRepository         gymRatingRepository;
    private final CoachRatingRepository       coachRatingRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final ClientMembershipRepository  clientMembershipRepository;
    private final RatingAggregateService      ratingAggregateService;

    @Override
    @Transactional
    public GymRatingResponse submit(Long classRegistrationId, SubmitGymRatingRequest request) {
        ClassRegistration reg = classRegistrationRepository.findById(classRegistrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + classRegistrationId));

        if (!reg.getClient().getId().equals(request.clientProfileId())) {
            throw new ConflictException("This registration does not belong to that client.");
        }
        // Same rule as sessions: rated once the coach has marked it completed.
        if (reg.getStatus() != RegistrationStatus.COMPLETED) {
            throw new ConflictException("A class can be rated once it has been marked completed.");
        }
        // Same rule as sessions: an unpaid place isn't a reviewable one.
        if (reg.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) {
            throw new ConflictException(
                    "This class's payment hasn't been confirmed yet, so it can't be rated.");
        }
        if (gymRatingRepository.findByClassRegistrationId(classRegistrationId).isPresent()) {
            throw new ConflictException("This class has already been rated.");
        }
        if (request.stars() == null || request.stars() < 1 || request.stars() > 5) {
            throw new BadRequestException("Stars must be between 1 and 5.");
        }

        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));
        Gym gym = reg.getClassSchedule().getGym();

        // One written review per client per gym, and per client per coach — but
        // the two caps are independent. Rather than rejecting the submission,
        // the prose is applied to whichever side still allows it: a client who
        // has already reviewed the coach can still review the gym, and a client
        // who has already reviewed the gym can still review the coach. Stars are
        // always recorded on both, since those are per-class.
        boolean hasReviewText = request.reviewText() != null && !request.reviewText().isBlank();
        boolean flagged = hasReviewText && ReviewModerationUtil.isFlagged(request.reviewText());
        boolean gymReviewAllowed = hasReviewText
                && !gymRatingRepository.hasWrittenReview(client.getId(), gym.getId());

        GymRating rating = gymRatingRepository.save(GymRating.builder()
                .classRegistration(reg)
                .client(client)
                .gym(gym)
                .stars(request.stars().shortValue())
                .reviewText(gymReviewAllowed ? request.reviewText() : null)
                .moderationStatus(gymReviewAllowed && flagged
                        ? ModerationStatus.PENDING : ModerationStatus.VISIBLE)
                .build());

        // US-57c — the same star value also counts toward the coach who ran the
        // class, so a coach's average reflects their group work as well as their
        // 1:1 sessions. Written as a CoachRating row because every coach average
        // (profile, search ranking, top-coach badge, and the gym's own blended
        // score) already aggregates that table by coach id.
        CoachProfile coach = reg.getClassSchedule().getCoachProfile();
        if (coach != null && coachRatingRepository.findByClassRegistrationId(classRegistrationId).isEmpty()) {
            boolean coachReviewAllowed = hasReviewText
                    && !coachRatingRepository.hasWrittenReview(client.getId(), coach.getId());
            coachRatingRepository.save(CoachRating.builder()
                    .classRegistration(reg)
                    .client(client)
                    .coach(coach)
                    .stars(request.stars().shortValue())
                    .reviewText(coachReviewAllowed ? request.reviewText() : null)
                    .moderationStatus(coachReviewAllowed && flagged
                            ? ModerationStatus.PENDING : ModerationStatus.VISIBLE)
                    .build());
            ratingAggregateService.recomputeCoach(coach.getId());
        }

        // Recomputed after the coach rating above, because a gym's blended score
        // folds in its affiliated coaches' ratings.
        ratingAggregateService.recomputeGym(gym.getId());

        return toResponse(rating);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymRatingResponse> listForGym(Long gymId) {
        return gymRatingRepository.findVisibleByGymId(gymId).stream().map(this::toResponse).toList();
    }

    /**
     * Rating a membership that has run out.
     *
     * The membership equivalent of rating an ended package. Same two conditions
     * everything else in this app is rated on: it is over, and it was paid for
     * — an unconfirmed cash membership never counted as active, so there is
     * nothing to review.
     */
    @Override
    @Transactional
    public GymRatingResponse submitForMembership(Long clientMembershipId, SubmitGymRatingRequest request) {
        ClientMembership membership = clientMembershipRepository.findById(clientMembershipId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Membership not found: " + clientMembershipId));

        if (!membership.getClient().getId().equals(request.clientProfileId())) {
            throw new ConflictException("This membership does not belong to that client.");
        }
        if (!membership.getExpiresAt().isBefore(java.time.LocalDateTime.now())) {
            throw new ConflictException("This membership hasn't ended yet.");
        }
        if (membership.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) {
            throw new ConflictException(
                    "This membership's payment was never confirmed, so it can't be rated.");
        }
        if (gymRatingRepository.findByClientMembershipId(clientMembershipId).isPresent()) {
            throw new ConflictException("This membership has already been rated.");
        }
        if (request.stars() == null || request.stars() < 1 || request.stars() > 5) {
            throw new BadRequestException("Stars must be between 1 and 5.");
        }

        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));

        GymRating rating = gymRatingRepository.save(GymRating.builder()
                .clientMembership(membership)
                .client(client)
                .gym(membership.getGym())
                .stars(request.stars().shortValue())
                .reviewText(request.reviewText())
                .moderationStatus(ReviewModerationUtil.isFlagged(request.reviewText())
                        ? ModerationStatus.PENDING : ModerationStatus.VISIBLE)
                .build());

        ratingAggregateService.recomputeGym(membership.getGym().getId());
        return toResponse(rating);
    }

    private GymRatingResponse toResponse(GymRating r) {
        return new GymRatingResponse(
                r.getId(),
                r.getClassRegistration() == null ? null : r.getClassRegistration().getId(),
                r.getClientMembership() == null ? null : r.getClientMembership().getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getGym().getId(),
                r.getStars().intValue(),
                r.getReviewText(),
                r.getCreatedAt()
        );
    }
}
