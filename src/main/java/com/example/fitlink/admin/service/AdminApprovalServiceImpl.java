package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.RejectRequest;
import com.example.fitlink.admin.dto.AdminDtos.SetGymRevenueShareRequest;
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
public class AdminApprovalServiceImpl implements AdminApprovalService {

    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository          gymRepository;

    @Override @Transactional(readOnly = true)
    public List<CoachProfileResponse> listPendingCoaches() {
        return coachProfileRepository.findByApprovalStatus(ApprovalStatus.PENDING)
                .stream().map(this::toCoachResponse).toList();
    }

    @Override @Transactional
    public CoachProfileResponse approveCoach(Long coachProfileId) {
        CoachProfile c = findCoach(coachProfileId);
        c.setApprovalStatus(ApprovalStatus.APPROVED); c.setRejectionReason(null);
        return toCoachResponse(coachProfileRepository.save(c));
    }

    @Override @Transactional
    public CoachProfileResponse rejectCoach(Long coachProfileId, RejectRequest request) {
        CoachProfile c = findCoach(coachProfileId);
        c.setApprovalStatus(ApprovalStatus.REJECTED);
        c.setRejectionReason(request.reason()); c.setRejectionSeen(false);
        return toCoachResponse(coachProfileRepository.save(c));
    }

    @Override @Transactional
    public CoachProfileResponse setGymRevenueShare(Long coachProfileId, SetGymRevenueShareRequest req) {
        CoachProfile c = findCoach(coachProfileId);
        c.setGymRevenueSharePercentage(req.percentage());
        return toCoachResponse(coachProfileRepository.save(c));
    }

    @Override @Transactional(readOnly = true)
    public List<GymResponse> listPendingGyms() {
        return gymRepository.findByApprovalStatus(ApprovalStatus.PENDING)
                .stream().map(this::toGymResponse).toList();
    }

    @Override @Transactional
    public GymResponse approveGym(Long gymId) {
        Gym g = findGym(gymId); g.setApprovalStatus(ApprovalStatus.APPROVED); g.setRejectionReason(null);
        return toGymResponse(gymRepository.save(g));
    }

    @Override @Transactional
    public GymResponse rejectGym(Long gymId, RejectRequest request) {
        Gym g = findGym(gymId);
        g.setApprovalStatus(ApprovalStatus.REJECTED);
        g.setRejectionReason(request.reason()); g.setRejectionSeen(false);
        return toGymResponse(gymRepository.save(g));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private CoachProfile findCoach(Long id) {
        return coachProfileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + id));
    }

    private Gym findGym(Long id) {
        return gymRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + id));
    }

    private CoachProfileResponse toCoachResponse(CoachProfile c) {
        List<String> specialtyNames = c.getSpecialties() == null ? List.of() :
                c.getSpecialties().stream().map(Specialty::getName).toList();

        String pendingRejection = (c.getApprovalStatus() == ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(c.getRejectionSeen())) ? c.getRejectionReason() : null;

        String affiliatedGymDisplay = c.getAffiliatedGym() != null
                ? c.getAffiliatedGym().getBusinessName()
                : (c.getAffiliatedGymName() != null && !c.getAffiliatedGymName().isBlank()
                   ? c.getAffiliatedGymName() : null);

        return new CoachProfileResponse(
                c.getId(), c.getUser().getId(), c.getUser().getFullName(), c.getBio(),
                c.getPhotoImage(),
                c.getExperienceYears(),
                // Admin approval screens don't render the history, so the extra
                // per-coach query isn't worth paying for on a list endpoint.
                List.of(),
                c.getExperienceDescription(),
                c.getIsIndependent(), c.getOffersOnline(), c.getCity(),
                c.getApprovalStatus().name(), pendingRejection, specialtyNames,
                c.getGymRevenueSharePercentage(),
                null, null,
                c.getUser().getDateOfBirth(),
                affiliatedGymDisplay,
                c.getUser().getPhoneNumber(),
                c.getAverageRating(),
                c.getRatingCount(),
                c.getIsVerifiedTopCoach(),
                c.getAffiliatedGym() != null ? c.getAffiliatedGym().getId() : null,
                c.getBlockJobOffers(),
                c.getMinNoticeHours()
        );
    }

    private GymResponse toGymResponse(Gym g) {
        String pendingRejection = (g.getApprovalStatus() == ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(g.getRejectionSeen())) ? g.getRejectionReason() : null;
        return new GymResponse(g.getId(), g.getBusinessName(), g.getBuildingNumber(),
                g.getStreetName(), g.getArea(), g.getAddress(), g.getCity(),
                g.getGovernorate(), g.getGoogleMapsUrl(), g.getBio(), g.getCoverImage(),
                g.getApprovalStatus().name(),
                pendingRejection, g.getAverageRating(), g.getRatingCount(), g.getAutoAssignCoaches());
    }
}
