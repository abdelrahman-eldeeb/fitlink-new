package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.RejectRequest;
import com.example.fitlink.admin.dto.AdminDtos.SetGymRevenueShareRequest;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.dto.GymDtos.GymResponse;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
/**
 * US-10a - the gatekeeper for coaches and gyms going live on the platform.
 * Nothing else in the codebase flips a CoachProfile/Gym from PENDING to
 * APPROVED except the two approve* methods here.
 */
public class AdminApprovalServiceImpl implements AdminApprovalService {

    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;

    /** toCoachResponse() reads coach.getSpecialties() (lazy collection) and
     *  coach.getUser().getFullName() (lazy single-valued association) -
     *  both need this method's whole body, including the mapping, to run
     *  inside one transaction since open-in-view=false. */
    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> listPendingCoaches() {
        return coachProfileRepository.findByApprovalStatus(ApprovalStatus.PENDING).stream()
                .map(this::toCoachResponse)
                .toList();
    }

    @Override
    @Transactional
    public CoachProfileResponse approveCoach(Long coachProfileId) {
        CoachProfile coach = findCoach(coachProfileId);
        coach.setApprovalStatus(ApprovalStatus.APPROVED);
        coach.setRejectionReason(null);
        return toCoachResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional
    public CoachProfileResponse rejectCoach(Long coachProfileId, RejectRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        coach.setApprovalStatus(ApprovalStatus.REJECTED);
        coach.setRejectionReason(request.reason());
        return toCoachResponse(coachProfileRepository.save(coach));
    }

    /** Admin types in whatever % was verbally agreed between the gym and
     *  this specific coach - there's no platform-wide formula. Guarded so
     *  you can't set a share for a coach who isn't even affiliated with a
     *  gym, which would be a meaningless number with nothing to apply to. */
    @Override
    @Transactional
    public CoachProfileResponse setGymRevenueShare(Long coachProfileId, SetGymRevenueShareRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        if (coach.getAffiliatedGym() == null) {
            throw new ConflictException("Coach is not affiliated with a gym - nothing to split.");
        }
        coach.setGymRevenueSharePercentage(request.percentage());
        return toCoachResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional(readOnly = true)
    public List<GymResponse> listPendingGyms() {
        return gymRepository.findByApprovalStatus(ApprovalStatus.PENDING).stream()
                .map(this::toGymResponse)
                .toList();
    }

    @Override
    @Transactional
    public GymResponse approveGym(Long gymId) {
        Gym gym = findGym(gymId);
        gym.setApprovalStatus(ApprovalStatus.APPROVED);
        gym.setRejectionReason(null);
        return toGymResponse(gymRepository.save(gym));
    }

    @Override
    @Transactional
    public GymResponse rejectGym(Long gymId, RejectRequest request) {
        Gym gym = findGym(gymId);
        gym.setApprovalStatus(ApprovalStatus.REJECTED);
        gym.setRejectionReason(request.reason());
        return toGymResponse(gymRepository.save(gym));
    }

    private CoachProfile findCoach(Long coachProfileId) {
        return coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));
    }

    private Gym findGym(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private CoachProfileResponse toCoachResponse(CoachProfile coach) {
        List<String> specialtyNames = coach.getSpecialties().stream()
                .map(Specialty::getName).toList();
        String pendingRejection = (coach.getApprovalStatus() == com.example.fitlink.common.model.ApprovalStatus.REJECTED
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
                null,  // certificationPdfStatus — in coach_certifications table now
                null   // certificationPdfRejection
        );
    }

    private GymResponse toGymResponse(Gym gym) {
        String pendingRejection = (gym.getApprovalStatus() == com.example.fitlink.common.model.ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(gym.getRejectionSeen()))
                ? gym.getRejectionReason() : null;
        return new GymResponse(
                gym.getId(),
                gym.getBusinessName(),
                gym.getBuildingNumber(),
                gym.getStreetName(),
                gym.getArea(),
                gym.getAddress(),
                gym.getCity(),
                gym.getGovernorate(),
                gym.getGoogleMapsUrl(),
                gym.getApprovalStatus().name(),
                pendingRejection
        );
    }
}
