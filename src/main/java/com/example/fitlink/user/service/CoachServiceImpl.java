package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CoachServiceImpl implements CoachService {

    private final CoachProfileRepository coachProfileRepository;
    private final SpecialtyRepository specialtyRepository;

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByCoachProfileId(Long coachProfileId) {
        return toResponse(findCoach(coachProfileId));
    }

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByUserId(Long userId) {
        CoachProfile coach = coachProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach profile not found for user: " + userId));
        return toResponse(coach);
    }

    /**
     * Case-insensitive partial match on full name OR city.
     * search = null/blank → return all approved coaches.
     */
    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> search(String search, Long specialtyId, boolean onlineOnly) {
        String trimmed = search == null ? "" : search.trim();
        // Build the LIKE pattern in Java — avoids Hibernate 6 CONCAT-in-LIKE issues
        String pattern = "%" + trimmed.toLowerCase() + "%";
        return coachProfileRepository
                .search(trimmed, pattern, specialtyId, onlineOnly)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public CoachProfileResponse updateSpecialties(Long coachProfileId,
                                                   UpdateCoachSpecialtiesRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        Set<Specialty> specialties = request.specialtyIds().stream()
                .map(id -> specialtyRepository.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException(
                                "Specialty not found: " + id)))
                .collect(Collectors.toSet());
        coach.setSpecialties(specialties);
        return toResponse(coachProfileRepository.save(coach));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private CoachProfile findCoach(Long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach not found: " + coachProfileId));
    }

    private CoachProfileResponse toResponse(CoachProfile coach) {
        List<String> specialtyNames = coach.getSpecialties().stream()
                .map(Specialty::getName).sorted().toList();

        String pendingRejection = (coach.getApprovalStatus() ==
                com.example.fitlink.common.model.ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(coach.getRejectionSeen()))
                ? coach.getRejectionReason() : null;

        return new CoachProfileResponse(
                coach.getId(),
                coach.getUser().getId(),
                coach.getUser().getFullName(),
                coach.getBio(),
                coach.getExperienceYears(),
                coach.getExperienceDescription(),
                coach.getIsIndependent(),
                coach.getOffersOnline(),
                coach.getCity(),
                coach.getApprovalStatus().name(),
                pendingRejection,
                specialtyNames,
                coach.getGymRevenueSharePercentage(),
                null,  // certificationPdfStatus — now in coach_certifications table
                null   // certificationPdfRejection
        );
    }
}
