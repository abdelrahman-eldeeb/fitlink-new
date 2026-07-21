package com.example.fitlink.rating.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.rating.dto.RatingDtos.CoachRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitCoachRatingRequest;
import com.example.fitlink.rating.model.CoachRating;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** US-13a + US-14 — submitting a rating also recomputes the coach's
 *  denormalized average and flips the verified-top-coach badge. */
@Service
@RequiredArgsConstructor
public class CoachRatingServiceImpl implements CoachRatingService {

    /** US-14 — one named constant so the bar is a one-line change later. */
    static final BigDecimal TOP_COACH_THRESHOLD = new BigDecimal("4.8");

    private final CoachRatingRepository   coachRatingRepository;
    private final BookingRepository       bookingRepository;
    private final CoachProfileRepository  coachProfileRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public CoachRatingResponse submit(Long bookingId, SubmitCoachRatingRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (!booking.getClient().getId().equals(request.clientProfileId())) {
            throw new ConflictException("This booking does not belong to that client.");
        }
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw new ConflictException("Only completed sessions can be rated.");
        }
        if (coachRatingRepository.findByBookingId(bookingId).isPresent()) {
            throw new ConflictException("This session has already been rated.");
        }
        if (request.stars() == null || request.stars() < 1 || request.stars() > 5) {
            throw new ConflictException("Stars must be between 1 and 5.");
        }

        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));
        CoachProfile coach = booking.getCoach();

        CoachRating rating = coachRatingRepository.save(CoachRating.builder()
                .booking(booking)
                .client(client)
                .coach(coach)
                .stars(request.stars().shortValue())
                .reviewText(request.reviewText())
                .build());

        recomputeCoachAggregate(coach);

        return toResponse(rating);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachRatingResponse> listForCoach(Long coachProfileId) {
        return coachRatingRepository.findByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    private void recomputeCoachAggregate(CoachProfile coach) {
        Double avg = coachRatingRepository.averageStarsForCoach(coach.getId());
        long count = coachRatingRepository.countForCoach(coach.getId());

        BigDecimal average = avg == null ? null : BigDecimal.valueOf(avg).setScale(2, RoundingMode.HALF_UP);
        coach.setAverageRating(average);
        coach.setRatingCount((int) count);
        coach.setIsVerifiedTopCoach(average != null && average.compareTo(TOP_COACH_THRESHOLD) >= 0);
        coachProfileRepository.save(coach);
    }

    private CoachRatingResponse toResponse(CoachRating r) {
        return new CoachRatingResponse(
                r.getId(),
                r.getBooking().getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getCoach().getId(),
                r.getStars().intValue(),
                r.getReviewText(),
                r.getCreatedAt()
        );
    }
}
