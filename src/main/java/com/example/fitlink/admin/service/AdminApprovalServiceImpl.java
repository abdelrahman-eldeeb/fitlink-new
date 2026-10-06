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
    private final com.example.fitlink.file.service.FileStorageService files;
    private final com.example.fitlink.common.notification.NotificationService notificationService;
    private final com.example.fitlink.common.crypto.TokenCipher tokenCipher;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AdminApprovalServiceImpl.class);

    /**
     * Decrypts one coach's national ID for the admin reviewing them. Asked for
     * one coach at a time, never in a list, and each read is logged — who and
     * whose, never the number — so a look at the logs answers "who has seen it".
     */
    @Override
    @Transactional(readOnly = true)
    public com.example.fitlink.admin.dto.AdminDtos.CoachNationalIdResponse revealCoachNationalId(Long coachProfileId, Long adminUserId) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
        String encrypted = coach.getNationalIdEncrypted();
        log.info("admin {} viewed the national ID of coach profile {}", adminUserId, coachProfileId);
        return new com.example.fitlink.admin.dto.AdminDtos.CoachNationalIdResponse(
                coachProfileId, encrypted == null ? null : tokenCipher.decrypt(encrypted));
    }

    @Override @Transactional(readOnly = true)
    public List<CoachProfileResponse> listPendingCoaches() {
        return coachProfileRepository.findByApprovalStatus(ApprovalStatus.PENDING)
                .stream().map(this::toCoachResponse).toList();
    }

    @Override @Transactional
    public CoachProfileResponse approveCoach(Long coachProfileId) {
        CoachProfile c = findCoach(coachProfileId);
        c.setApprovalStatus(ApprovalStatus.APPROVED); c.setRejectionReason(null); c.setRejectedAt(null);
        // Approval is the moment a coach can finally publish availability and
        // sell — and nothing on their own screens announces it, so until now
        // they found out by checking back on the off chance.
        notificationService.notify(c.getUser().getId(), "You're approved",
                "An admin approved your coach account. You can now publish availability and sell packages.",
                "account.coachApproved", java.util.Map.of());
        return toCoachResponse(coachProfileRepository.save(c));
    }

    @Override @Transactional
    public CoachProfileResponse rejectCoach(Long coachProfileId, RejectRequest request) {
        CoachProfile c = findCoach(coachProfileId);
        c.setApprovalStatus(ApprovalStatus.REJECTED);
        c.setRejectionReason(request.reason()); c.setRejectionSeen(false);
        // Starts the 30 days after which the certificates are deleted (phase_ca).
        c.setRejectedAt(java.time.LocalDateTime.now());
        notificationService.notify(c.getUser().getId(), "Your account wasn't approved",
                "An admin reviewed your coach account: " + request.reason(),
                "account.coachRejected", java.util.Map.of("reason", String.valueOf(request.reason())));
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
        notifyGymManager(g, "You're approved",
                "An admin approved your gym. You can now schedule classes and sell memberships.",
                "account.gymApproved", java.util.Map.of());
        return toGymResponse(gymRepository.save(g));
    }

    @Override @Transactional
    public GymResponse rejectGym(Long gymId, RejectRequest request) {
        Gym g = findGym(gymId);
        g.setApprovalStatus(ApprovalStatus.REJECTED);
        g.setRejectionReason(request.reason()); g.setRejectionSeen(false);
        notifyGymManager(g, "Your gym wasn't approved",
                "An admin reviewed your gym: " + request.reason(),
                "account.gymRejected",
                java.util.Map.of("reason", String.valueOf(request.reason())));
        return toGymResponse(gymRepository.save(g));
    }

    /** A gym is notified through its manager's user account — the gym itself has
     *  no user id, and the inbox is keyed by user. Silently skipped when a gym
     *  has no manager attached, which is possible for seeded rows. */
    private void notifyGymManager(Gym g, String subject, String message,
                                  String messageKey, java.util.Map<String, String> params) {
        if (g.getManager() != null && g.getManager().getId() != null) {
            notificationService.notify(g.getManager().getId(), subject, message, messageKey, params);
        }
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
                files.urlOrInline(c.getPhotoFile(), c.getPhotoImage()),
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
                c.getMinNoticeHours(),
                com.example.fitlink.common.util.SuspensionGate.inPersonPaused(c),
                c.getLatitude(), c.getLongitude(), false, null,
                null, null, c.getCreatedAt()
        );
    }

    private GymResponse toGymResponse(Gym g) {
        String pendingRejection = (g.getApprovalStatus() == ApprovalStatus.REJECTED
                && Boolean.FALSE.equals(g.getRejectionSeen())) ? g.getRejectionReason() : null;
        return new GymResponse(g.getId(), g.getBusinessName(), g.getBuildingNumber(),
                g.getStreetName(), g.getArea(), g.getAddress(), g.getCity(),
                g.getGovernorate(), g.getGoogleMapsUrl(), g.getBio(), files.urlOrInline(g.getCoverFile(), g.getCoverImage()),
                g.getApprovalStatus().name(),
                pendingRejection, g.getAverageRating(), g.getRatingCount(), g.getAutoAssignCoaches(),
                g.getLatitude(), g.getLongitude(), null, null);
    }
}
