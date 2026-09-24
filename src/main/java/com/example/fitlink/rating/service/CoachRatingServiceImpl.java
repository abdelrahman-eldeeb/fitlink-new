package com.example.fitlink.rating.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.rating.dto.RatingDtos.CoachRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.ReviewEligibilityResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitCoachRatingRequest;
import com.example.fitlink.rating.model.CoachRating;
import com.example.fitlink.rating.model.ModerationStatus;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** US-13a + US-14 — submitting a rating also recomputes the coach's (and,
 *  for a gym-affiliated coach, the gym's) denormalized average via
 *  RatingAggregateService, and flips the verified-top-coach badge. */
@Service
@RequiredArgsConstructor
public class CoachRatingServiceImpl implements CoachRatingService {

    private final CoachRatingRepository   coachRatingRepository;
    private final GymRatingRepository     gymRatingRepository;
    private final BookingRepository       bookingRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final RatingAggregateService  ratingAggregateService;

    @Override
    @Transactional
    public CoachRatingResponse submit(Long bookingId, SubmitCoachRatingRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        // An external booking (phase_bq) has no client, so nobody rates it.
        if (booking.getClient() == null || !booking.getClient().getId().equals(request.clientProfileId())) {
            throw new ConflictException("This booking does not belong to that client.");
        }
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw new ConflictException("Only completed sessions can be rated.");
        }
        // A session whose cash never arrived isn't a session the client is
        // entitled to review — the booking was cancelled and penalised. While
        // it is still PENDING the money hasn't been settled either way, so the
        // rating waits for the confirmation (or the auto-confirm sweep).
        if (booking.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) {
            throw new ConflictException(
                    "This session's payment hasn't been confirmed yet, so it can't be rated.");
        }
        if (coachRatingRepository.findByBookingId(bookingId).isPresent()) {
            throw new ConflictException("This session has already been rated.");
        }
        if (request.stars() == null || request.stars() < 1 || request.stars() > 5) {
            throw new BadRequestException("Stars must be between 1 and 5.");
        }

        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));
        CoachProfile coach = booking.getCoach();

        // One written review per client per coach. Stars stay per-session, so a
        // repeat rating is accepted with the prose dropped rather than rejected
        // outright — the client is still entitled to rate this session. The UI
        // hides the review box in that case (see the eligibility endpoint), so
        // this is a backstop rather than the normal path.
        boolean hasReviewText = request.reviewText() != null && !request.reviewText().isBlank();
        boolean reviewAllowed = hasReviewText
                && !coachRatingRepository.hasWrittenReview(client.getId(), coach.getId());

        CoachRating rating = coachRatingRepository.save(CoachRating.builder()
                .booking(booking)
                .client(client)
                .coach(coach)
                .stars(request.stars().shortValue())
                .reviewText(reviewAllowed ? request.reviewText() : null)
                .moderationStatus(reviewAllowed && ReviewModerationUtil.isFlagged(request.reviewText())
                        ? ModerationStatus.PENDING : ModerationStatus.VISIBLE)
                .build());

        ratingAggregateService.recomputeCoach(coach.getId());

        return toResponse(rating);
    }

    @Override
    @Transactional(readOnly = true)
    public ReviewEligibilityResponse reviewEligibility(Long clientProfileId, Long coachProfileId, Long gymId) {
        return new ReviewEligibilityResponse(
                coachProfileId == null
                        || !coachRatingRepository.hasWrittenReview(clientProfileId, coachProfileId),
                gymId == null
                        || !gymRatingRepository.hasWrittenReview(clientProfileId, gymId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachRatingResponse> listForCoach(Long coachProfileId) {
        return coachRatingRepository.findVisibleByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    private CoachRatingResponse toResponse(CoachRating r) {
        return new CoachRatingResponse(
                r.getId(),
                // Exactly one of these is set — a class-sourced rating has no booking.
                r.getBooking() == null ? null : r.getBooking().getId(),
                r.getClassRegistration() == null ? null : r.getClassRegistration().getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getCoach().getId(),
                r.getStars().intValue(),
                r.getReviewText(),
                r.getCreatedAt()
        );
    }
}
