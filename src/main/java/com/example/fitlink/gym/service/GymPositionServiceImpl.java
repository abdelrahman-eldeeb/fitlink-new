package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.gym.dto.GymDtos.CreateGymPositionRequest;
import com.example.fitlink.gym.dto.GymDtos.GymPositionResponse;
import com.example.fitlink.gym.model.ApplicationStatus;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.model.GymPosition;
import com.example.fitlink.gym.model.PositionStatus;
import com.example.fitlink.gym.repository.CoachApplicationRepository;
import com.example.fitlink.gym.repository.GymPositionRepository;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/** US-03c: gym posts/manages positions. US-03b: coaches browse them. */
@Service
@RequiredArgsConstructor
public class GymPositionServiceImpl implements GymPositionService {

    private final GymPositionRepository gymPositionRepository;
    private final GymRepository gymRepository;
    private final SpecialtyRepository specialtyRepository;
    private final CoachApplicationRepository coachApplicationRepository;

    @Override
    @Transactional
    public GymPositionResponse createPosition(Long gymId, CreateGymPositionRequest request) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));

        // specialtyId is optional on the request - only look it up if one
        // was actually provided, otherwise leave the position unspecialized.
        Specialty specialty = request.specialtyId() == null ? null
                : specialtyRepository.findById(request.specialtyId())
                .orElseThrow(() -> new ResourceNotFoundException("Specialty not found: " + request.specialtyId()));

        GymPosition position = gymPositionRepository.save(GymPosition.builder()
                .gym(gym)
                .title(request.title())
                .specialty(specialty)
                .description(request.description())
                .status(PositionStatus.OPEN)
                // Default to 1 if the gym didn't specify - the common case
                // of "I need one coach," not a multi-slot posting.
                .requiredCount(request.requiredCount() == null ? 1 : request.requiredCount())
                .build());

        return toResponse(position);
    }

    /** readOnly=true is required, not optional - toResponse() below reads
     *  position.getGym().getBusinessName() and .getSpecialty().getName(),
     *  both lazy @ManyToOne fields. With open-in-view=false, the session
     *  closes the instant the repository call returns unless this whole
     *  method (mapping included) runs inside one transaction. */
    @Override
    @Transactional(readOnly = true)
    public List<GymPositionResponse> searchOpenPositions(String city, Long specialtyId,
                                                        BigDecimal minGymRating) {
        return gymPositionRepository.search(city, specialtyId).stream()
                // A suspended or unapproved gym is not hiring on FitLink.
                .filter(p -> com.example.fitlink.common.util.Discoverability.listed(p.getGym()))
                .map(this::toResponse)
                // Hard cutoff, matching how minRating works in coach search: an
                // unrated gym can't clear a bar, so it drops out too.
                .filter(p -> minGymRating == null
                        || (p.gymAverageRating() != null
                            && p.gymAverageRating().compareTo(minGymRating) >= 0))
                .toList();
    }

    /** Only live postings — a position the gym closed (or that auto-closed on
     *  being filled) drops off the gym's list rather than lingering as clutter.
     *  The row itself is kept: its accepted applications, and the coaches hired
     *  through them, still reference it. */
    @Override
    @Transactional(readOnly = true)
    public List<GymPositionResponse> listForGym(Long gymId) {
        return gymPositionRepository.findByGymId(gymId).stream()
                .filter(p -> p.getStatus() != PositionStatus.CLOSED)
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public void closePosition(Long positionId) {
        GymPosition position = gymPositionRepository.findById(positionId)
                .orElseThrow(() -> new ResourceNotFoundException("Position not found: " + positionId));
        position.setStatus(PositionStatus.CLOSED);
        gymPositionRepository.save(position);
    }

    private GymPositionResponse toResponse(GymPosition position) {
        // acceptedCount lets the gym/admin see "2 of 4 filled" at a glance
        // without a separate endpoint.
        long acceptedCount = coachApplicationRepository
                .countByGymPositionIdAndStatus(position.getId(), ApplicationStatus.ACCEPTED);

        return new GymPositionResponse(
                position.getId(),
                position.getTitle(),
                position.getGym().getId(),
                position.getGym().getBusinessName(),
                position.getGym().getCity(),
                position.getGym().getAverageRating(),
                position.getSpecialty() == null ? null : position.getSpecialty().getName(),
                position.getStatus().name(),
                position.getRequiredCount(),
                acceptedCount
        );
    }
}
