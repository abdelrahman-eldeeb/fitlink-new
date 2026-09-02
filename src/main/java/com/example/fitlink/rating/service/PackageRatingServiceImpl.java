package com.example.fitlink.rating.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.rating.dto.RatingDtos.PackageRatingResponse;
import com.example.fitlink.rating.dto.RatingDtos.SubmitPackageRatingRequest;
import com.example.fitlink.rating.model.ModerationStatus;
import com.example.fitlink.rating.model.PackageRating;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PackageRatingServiceImpl implements PackageRatingService {

    private final PackageRatingRepository packageRatingRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final com.example.fitlink.booking.repository.BookingRepository bookingRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final RatingAggregateService  ratingAggregateService;

    @Override
    @Transactional
    public PackageRatingResponse submit(Long clientPackageId, SubmitPackageRatingRequest request) {
        ClientPackage clientPackage = clientPackageRepository.findById(clientPackageId)
                .orElseThrow(() -> new ResourceNotFoundException("Client package not found: " + clientPackageId));

        if (!clientPackage.getClient().getId().equals(request.clientProfileId())) {
            throw new ConflictException("This package does not belong to that client.");
        }
        if (!hasEnded(clientPackage)) {
            throw new ConflictException("This package hasn't ended yet.");
        }
        if (packageRatingRepository.findByClientPackageId(clientPackageId).isPresent()) {
            throw new ConflictException("This package has already been rated.");
        }
        if (request.stars() == null || request.stars() < 1 || request.stars() > 5) {
            throw new BadRequestException("Stars must be between 1 and 5.");
        }

        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));

        PackageRating rating = packageRatingRepository.save(PackageRating.builder()
                .clientPackage(clientPackage)
                .client(client)
                .coach(clientPackage.getCoach())
                .stars(request.stars().shortValue())
                .reviewText(request.reviewText())
                .moderationStatus(ReviewModerationUtil.isFlagged(request.reviewText())
                        ? ModerationStatus.PENDING : ModerationStatus.VISIBLE)
                .build());

        ratingAggregateService.recomputeCoach(clientPackage.getCoach().getId());

        return toResponse(rating);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PackageRatingResponse> listForCoach(Long coachProfileId) {
        return packageRatingRepository.findVisibleByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    /**
     * Whether the package is genuinely finished, and so reviewable.
     *
     * Running the session count down to zero is not enough: the count drops when
     * the last session is *booked*, which can be weeks before it happens. Rating
     * then would be reviewing a package the client hasn't finished using. So a
     * session-count package has ended only once nothing bought with it is still
     * ahead. A time-based one ends when its final day does.
     */
    private boolean hasEnded(ClientPackage cp) {
        LocalDateTime now = LocalDateTime.now();
        boolean expired = cp.getExpiresAt() != null && cp.getExpiresAt().isBefore(now);
        boolean exhausted = cp.getSessionsRemaining() != null
                && cp.getSessionsRemaining() <= 0
                && !bookingRepository.existsUnfinishedForClientPackage(cp.getId(), now);
        return expired || exhausted;
    }

    private PackageRatingResponse toResponse(PackageRating r) {
        return new PackageRatingResponse(
                r.getId(),
                r.getClientPackage().getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getCoach().getId(),
                r.getStars().intValue(),
                r.getReviewText(),
                r.getCreatedAt()
        );
    }
}
