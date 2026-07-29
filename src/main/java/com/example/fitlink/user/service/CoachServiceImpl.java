package com.example.fitlink.user.service;

import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.sessiontype.model.SessionCategory;
import com.example.fitlink.sessiontype.repository.CoachSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.SessionTypeRepository;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CoachServiceImpl implements CoachService {

    private final CoachProfileRepository coachProfileRepository;
    private final SpecialtyRepository    specialtyRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final CoachPackageRepository coachPackageRepository;
    private final SessionTypeRepository sessionTypeRepository;
    private final CoachSessionPricingRepository coachSessionPricingRepository;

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
        coach.setBlockJobOffers(request.blockJobOffers());
        coach.setMinNoticeHours(request.minNoticeHours());
        coach.setAllowClientWorkoutLogging(Boolean.TRUE.equals(request.allowClientWorkoutLogging()));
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

    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> recommend(Long clientProfileId, BigDecimal minRating,
            Boolean availableOnly, String search, Long specialtyId, Boolean onlineOnly,
            String packageType, Integer packageValue,
            BigDecimal packageMinPrice, BigDecimal packageMaxPrice) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));

        Set<Long> goalIds = client.getFitnessGoals() == null ? Set.of() :
                client.getFitnessGoals().stream().map(Specialty::getId).collect(Collectors.toSet());
        String clientCity = client.getCity();

        // Only resolve the "Individual Session" SessionType once (not per
        // coach) when the client is filtering by it.
        Long individualSessionTypeId = "INDIVIDUAL_SESSION".equals(packageType)
                ? sessionTypeRepository.findFirstByCategoryAndNameContainingIgnoreCase(SessionCategory.COACH, "individual")
                        .map(t -> t.getId()).orElse(null)
                : null;

        // Hard filters: approval status, name/city text, specialty, online-only
        // (reusing the same query the plain /search endpoint uses), plus
        // availability, which stays a strict on/off gate since "closest to
        // farthest" doesn't meaningfully apply to a boolean.
        String trimmed = search == null ? "" : search.trim();
        String lower = trimmed.toLowerCase();
        List<CoachProfile> candidates = coachProfileRepository
                .search(trimmed, lower + "%", "%" + lower + "%", specialtyId, Boolean.TRUE.equals(onlineOnly));

        return candidates.stream()
                .filter(c -> !Boolean.TRUE.equals(availableOnly) || hasUpcomingOpenSlot(c.getId()))
                // Hard cutoff: a coach rated below the chosen minimum is excluded
                // entirely, not just ranked lower.
                .filter(c -> minRating == null
                        || (c.getAverageRating() != null && c.getAverageRating().compareTo(minRating) >= 0))
                // Hard filter: once a package type is chosen, only coaches who
                // actually offer that kind of package (or individual-session
                // pricing) show up at all.
                .filter(c -> packageType == null || offersPackageType(c.getId(), packageType, individualSessionTypeId))
                .sorted(Comparator.comparingDouble((CoachProfile c) -> matchScore(
                        c, goalIds, clientCity, minRating, packageType, packageValue,
                        packageMinPrice, packageMaxPrice, individualSessionTypeId)).reversed())
                .map(this::toResponse)
                .toList();
    }

    private boolean offersPackageType(Long coachProfileId, String packageType, Long individualSessionTypeId) {
        if ("INDIVIDUAL_SESSION".equals(packageType)) {
            return individualSessionTypeId != null
                    && coachSessionPricingRepository.findByCoachIdAndSessionTypeId(coachProfileId, individualSessionTypeId).isPresent();
        }
        return coachPackageRepository.findActiveByCoachId(coachProfileId).stream()
                .anyMatch(p -> packageType.equals(p.getPackageType().name()));
    }

    /** Higher score = closer match; results are sorted descending by this,
     *  i.e. "closest to farthest" across every Refine criterion at once.
     *  Fitness-goal overlap and same-city are the base ranking signal;
     *  rating/package criteria then nudge the score up (closer to the
     *  client's target) or down (farther from it) rather than excluding a
     *  coach outright the way a hard filter would. */
    private double matchScore(CoachProfile coach, Set<Long> goalIds, String clientCity,
            BigDecimal minRating, String packageType, Integer packageValue,
            BigDecimal packageMinPrice, BigDecimal packageMaxPrice, Long individualSessionTypeId) {
        int goalOverlap = coach.getSpecialties() == null ? 0 : (int) coach.getSpecialties().stream()
                .filter(s -> goalIds.contains(s.getId())).count();
        boolean cityMatch = clientCity != null && !clientCity.isBlank()
                && coach.getCity() != null && coach.getCity().equalsIgnoreCase(clientCity);
        int ratingBoost = coach.getAverageRating() == null ? 0 : coach.getAverageRating().intValue();
        double score = goalOverlap * 10 + (cityMatch ? 5 : 0) + ratingBoost;

        // Rating proximity: reward margin above the requested minimum;
        // penalize (rather than exclude) coaches below it or with no rating yet.
        if (minRating != null) {
            double actual = coach.getAverageRating() == null ? 0 : coach.getAverageRating().doubleValue();
            score += (actual - minRating.doubleValue());
        }

        // Package criteria only apply once the client has picked a package
        // type in Refine; the price range is scoped to that same selection
        // (its packages, or the individual-session price) rather than a
        // generic always-visible price field.
        if ("INDIVIDUAL_SESSION".equals(packageType)) {
            if (packageMinPrice != null || packageMaxPrice != null) {
                double distance = individualSessionPriceDistance(
                        coach.getId(), individualSessionTypeId, packageMinPrice, packageMaxPrice);
                score -= distance * 0.05;
            }
        } else if (packageType != null) {
            if (packageValue != null) {
                score -= packageDistance(coach.getId(), packageType, packageValue) * 2;
            }
            if (packageMinPrice != null || packageMaxPrice != null) {
                double distance = packagePriceDistance(coach.getId(), packageType, packageMinPrice, packageMaxPrice);
                score -= distance * 0.05;
            }
        }

        return score;
    }

    private static final double NO_MATCH_PENALTY = 1000;

    private double packagePriceDistance(Long coachProfileId, String packageType, BigDecimal minPrice, BigDecimal maxPrice) {
        List<com.example.fitlink.pkg.model.CoachPackage> packages = coachPackageRepository
                .findActiveByCoachId(coachProfileId).stream()
                .filter(p -> packageType.equals(p.getPackageType().name()))
                .toList();
        if (packages.isEmpty()) return NO_MATCH_PENALTY;
        return packages.stream().mapToDouble(p -> priceBandDistance(p.getPrice(), minPrice, maxPrice)).min().orElse(NO_MATCH_PENALTY);
    }

    private double individualSessionPriceDistance(Long coachProfileId, Long sessionTypeId,
            BigDecimal minPrice, BigDecimal maxPrice) {
        if (sessionTypeId == null) return NO_MATCH_PENALTY;
        return coachSessionPricingRepository.findByCoachIdAndSessionTypeId(coachProfileId, sessionTypeId)
                .map(p -> priceBandDistance(p.getPriceEgp(), minPrice, maxPrice))
                .orElse(NO_MATCH_PENALTY);
    }

    private double priceBandDistance(BigDecimal price, BigDecimal minPrice, BigDecimal maxPrice) {
        double value = price.doubleValue();
        double lo = minPrice == null ? Double.NEGATIVE_INFINITY : minPrice.doubleValue();
        double hi = maxPrice == null ? Double.POSITIVE_INFINITY : maxPrice.doubleValue();
        if (value >= lo && value <= hi) return 0;
        return value < lo ? lo - value : value - hi;
    }

    private double packageDistance(Long coachProfileId, String packageType, Integer packageValue) {
        return coachPackageRepository.findActiveByCoachId(coachProfileId).stream()
                .filter(p -> packageType.equals(p.getPackageType().name()))
                .mapToDouble(p -> {
                    Integer actual = "SESSION_COUNT".equals(packageType) ? p.getSessionCount() : p.getDurationDays();
                    return actual == null ? NO_MATCH_PENALTY : Math.abs(actual - packageValue);
                })
                .min().orElse(NO_MATCH_PENALTY);
    }

    private boolean hasUpcomingOpenSlot(Long coachProfileId) {
        return !availabilitySlotRepository
                .findUpcomingOpenSlots(coachProfileId, LocalDate.now(), LocalTime.now()).isEmpty();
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
                coach.getAffiliatedGym() != null ? coach.getAffiliatedGym().getId() : null,
                coach.getBlockJobOffers(),
                coach.getMinNoticeHours(),
                coach.getAllowClientWorkoutLogging()
        );
    }
}
