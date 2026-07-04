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

import java.util.HashSet;
import java.util.List;

/** US-03a discovery — thin wrapper around the repository's custom search query.
 *  Read methods are @Transactional(readOnly = true): coach.getSpecialties() is
 *  a lazy collection, and with spring.jpa.open-in-view=false the DB session
 *  closes the instant the repository call returns - without an explicit
 *  transaction wrapping the whole method (including the toResponse() mapping
 *  below), touching that lazy collection throws LazyInitializationException. */
@Service
@RequiredArgsConstructor
public class CoachServiceImpl implements CoachService {

    private final CoachProfileRepository coachProfileRepository;
    private final SpecialtyRepository specialtyRepository;

    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> search(String city, boolean onlineOnly, Long specialtyId) {
        return coachProfileRepository.search(city, onlineOnly, specialtyId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByCoachProfileId(Long coachProfileId) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));
        return toResponse(coach);
    }

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByUserId(Long userId) {
        CoachProfile coach = coachProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found for user: " + userId));
        return toResponse(coach);
    }

    @Override
    @Transactional
    public CoachProfileResponse updateSpecialties(Long coachProfileId, UpdateCoachSpecialtiesRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));

        // findAllById silently skips any id that doesn't exist rather than
        // throwing - fine here since a bad id just means that one specialty
        // doesn't get attached, not a hard failure of the whole request.
        List<Specialty> specialties = specialtyRepository.findAllById(
                request.specialtyIds() == null ? List.of() : request.specialtyIds());

        // Full replace, not additive - setSpecialties(...) on the
        // @ManyToMany collection updates the coach_specialties join table
        // to exactly match this new set on save.
        coach.setSpecialties(new HashSet<>(specialties));
        return toResponse(coachProfileRepository.save(coach));
    }

    // coach.getSpecialties() returns Specialty entities; the response DTO
    // only needs their names as plain strings - this is exactly the kind
    // of "don't leak the entity" conversion the DTO layer exists for.
    @Override
    @Transactional
    public CoachProfileResponse acknowledgeRejection(Long coachProfileId) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));
        coach.setRejectionSeen(true);
        return toResponse(coachProfileRepository.save(coach));
    }

    private CoachProfileResponse toResponse(CoachProfile coach) {
        List<String> specialtyNames = coach.getSpecialties().stream().map(Specialty::getName).toList();
        // Only surface the rejection reason if it hasn't been seen yet —
        // once the modal is dismissed and PATCH .../acknowledge-rejection is
        // called, this field returns null and the modal never shows again.
        String pendingRejectionReason = (coach.getApprovalStatus() == com.example.fitlink.common.model.ApprovalStatus.REJECTED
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
                pendingRejectionReason,
                specialtyNames,
                coach.getGymRevenueSharePercentage(),
                null,  // certificationPdfStatus — looked up per-cert via CoachCertificationRepository
                null   // certificationPdfRejection
        );
    }
}
