package com.example.fitlink.rating.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.rating.dto.RatingDtos.GymRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitGymRatingRequest;
import com.example.fitlink.rating.model.GymRating;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** US-13b — submitting a rating also recomputes the gym's denormalized average. */
@Service
@RequiredArgsConstructor
public class GymRatingServiceImpl implements GymRatingService {

    private final GymRatingRepository         gymRatingRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final GymRepository               gymRepository;
    private final ClientProfileRepository     clientProfileRepository;

    @Override
    @Transactional
    public GymRatingResponse submit(Long classRegistrationId, SubmitGymRatingRequest request) {
        ClassRegistration reg = classRegistrationRepository.findById(classRegistrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + classRegistrationId));

        if (!reg.getClient().getId().equals(request.clientProfileId())) {
            throw new ConflictException("This registration does not belong to that client.");
        }
        if (reg.getStatus() != RegistrationStatus.ATTENDED) {
            throw new ConflictException("Only attended classes can be rated.");
        }
        if (gymRatingRepository.findByClassRegistrationId(classRegistrationId).isPresent()) {
            throw new ConflictException("This class has already been rated.");
        }
        if (request.stars() == null || request.stars() < 1 || request.stars() > 5) {
            throw new ConflictException("Stars must be between 1 and 5.");
        }

        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));
        Gym gym = reg.getClassSchedule().getGym();

        GymRating rating = gymRatingRepository.save(GymRating.builder()
                .classRegistration(reg)
                .client(client)
                .gym(gym)
                .stars(request.stars().shortValue())
                .reviewText(request.reviewText())
                .build());

        recomputeGymAggregate(gym);

        return toResponse(rating);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymRatingResponse> listForGym(Long gymId) {
        return gymRatingRepository.findByGymId(gymId).stream().map(this::toResponse).toList();
    }

    private void recomputeGymAggregate(Gym gym) {
        Double avg = gymRatingRepository.averageStarsForGym(gym.getId());
        long count = gymRatingRepository.countForGym(gym.getId());

        gym.setAverageRating(avg == null ? null : BigDecimal.valueOf(avg).setScale(2, RoundingMode.HALF_UP));
        gym.setRatingCount((int) count);
        gymRepository.save(gym);
    }

    private GymRatingResponse toResponse(GymRating r) {
        return new GymRatingResponse(
                r.getId(),
                r.getClassRegistration().getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getGym().getId(),
                r.getStars().intValue(),
                r.getReviewText(),
                r.getCreatedAt()
        );
    }
}
