package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CoachServiceImpl implements CoachService {

    private final CoachProfileRepository coachProfileRepository;
    private final SpecialtyRepository    specialtyRepository;

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByCoachProfileId(Long coachProfileId) {
        return toResponse(findCoach(coachProfileId));
    }

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByUserId(Long userId) {
        return toResponse(coachProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach profile not found for user: " + userId)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> search(String search, Long specialtyId, boolean onlineOnly) {
        String trimmed = search == null ? "" : search.trim();
        String lower = trimmed.toLowerCase();
        String namePattern = lower + "%";
        String cityPattern = "%" + lower + "%";
        return coachProfileRepository
                .search(trimmed, namePattern, cityPattern, specialtyId, onlineOnly)
                .stream()
                .sorted(Comparator.comparing(c -> c.getUser().getFullName()))
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> listByGym(Long gymId) {
        return coachProfileRepository.findByAffiliatedGymId(gymId)
                .stream()
                .sorted(Comparator.comparing(c -> c.getUser().getFullName()))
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
                        .orElseThrow(() -> new ResourceNotFoundException("Specialty not found: " + id)))
                .collect(Collectors.toSet());
        coach.setSpecialties(specialties);
        return toResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional
    public CoachProfileResponse updateProfile(Long coachProfileId, UpdateCoachProfileRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        coach.setBio(request.bio());
        coach.setExperienceYears(request.experienceYears());
        coach.setExperienceDescription(request.experienceDescription());
        coach.setCity(request.city());
        return toResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional
    public CoachProfileResponse acknowledgeRejection(Long coachProfileId) {
        CoachProfile coach = findCoach(coachProfileId);
        coach.setRejectionSeen(true);
        return toResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional
    public CoachProfileResponse removeFromGym(Long gymId, Long coachProfileId) {
        CoachProfile coach = findCoach(coachProfileId);
        if (coach.getAffiliatedGym() == null || !coach.getAffiliatedGym().getId().equals(gymId)) {
            throw new ConflictException("This coach is not affiliated with your gym.");
        }
        coach.setAffiliatedGym(null);
        coach.setAffiliatedGymName(null);
        coach.setIsIndependent(true);
        return toResponse(coachProfileRepository.save(coach));
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private CoachProfile findCoach(Long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
    }

    public CoachProfileResponse toResponse(CoachProfile coach) {
        List<String> specialtyNames = coach.getSpecialties() == null ? List.of() :
                coach.getSpecialties().stream().map(Specialty::getName).sorted().toList();

        String pendingRejection = (coach.getApprovalStatus() == ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(coach.getRejectionSeen()))
                ? coach.getRejectionReason() : null;

        // Gym affiliation display: prefer the linked platform gym name, fall back to free-text
        String affiliatedGymDisplay = null;
        if (coach.getAffiliatedGym() != null) {
            affiliatedGymDisplay = coach.getAffiliatedGym().getBusinessName();
        } else if (coach.getAffiliatedGymName() != null && !coach.getAffiliatedGymName().isBlank()) {
            affiliatedGymDisplay = coach.getAffiliatedGymName();
        }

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
                null,   // certificationPdfStatus — now in coach_certifications
                null,   // certificationPdfRejection
                coach.getUser().getDateOfBirth(),
                affiliatedGymDisplay,
                coach.getUser().getPhoneNumber(),
                coach.getAverageRating(),
                coach.getRatingCount(),
                coach.getIsVerifiedTopCoach(),
                coach.getAffiliatedGym() != null ? coach.getAffiliatedGym().getId() : null
        );
    }
}
