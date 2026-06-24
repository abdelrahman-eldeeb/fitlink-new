package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** US-03a discovery — thin wrapper around the repository's custom search query.
 *  Both methods are @Transactional(readOnly = true): coach.getSpecialties() is
 *  a lazy collection, and with spring.jpa.open-in-view=false the DB session
 *  closes the instant the repository call returns - without an explicit
 *  transaction wrapping the whole method (including the toResponse() mapping
 *  below), touching that lazy collection throws LazyInitializationException. */
@Service
@RequiredArgsConstructor
public class CoachServiceImpl implements CoachService {

    private final CoachProfileRepository coachProfileRepository;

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

    // coach.getSpecialties() returns Specialty entities; the response DTO
    // only needs their names as plain strings - this is exactly the kind
    // of "don't leak the entity" conversion the DTO layer exists for.
    private CoachProfileResponse toResponse(CoachProfile coach) {
        List<String> specialtyNames = coach.getSpecialties().stream().map(Specialty::getName).toList();
        return new CoachProfileResponse(
                coach.getId(),
                coach.getUser().getId(),
                coach.getUser().getFullName(),
                coach.getBio(),
                coach.getIsIndependent(),
                coach.getOffersOnline(),
                coach.getCity(),
                coach.getApprovalStatus().name(),
                specialtyNames,
                coach.getGymRevenueSharePercentage()
        );
    }
}
