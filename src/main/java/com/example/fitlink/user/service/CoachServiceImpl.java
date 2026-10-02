package com.example.fitlink.user.service;

import com.example.fitlink.common.geo.GeoPoint;
import com.example.fitlink.common.geo.LocationRequest;
import com.example.fitlink.common.geo.NearbyQuery;
import com.example.fitlink.common.geo.ProviderLocations;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.sessiontype.model.SessionCategory;
import com.example.fitlink.sessiontype.repository.CoachSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.GymSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.SessionTypeRepository;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.specialty.model.Specialty;
import com.example.fitlink.specialty.repository.SpecialtyRepository;
import com.example.fitlink.user.dto.UserDtos.CoachProfileResponse;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.dto.UserDtos.SetCoachSessionShareRequest;
import com.example.fitlink.user.dto.UserDtos.TrainingHistoryEntry;
import com.example.fitlink.user.model.CoachTrainingHistory;
import com.example.fitlink.user.repository.CoachTrainingHistoryRepository;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachProfileRequest;
import com.example.fitlink.user.dto.UserDtos.UpdateCoachSpecialtiesRequest;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.file.model.FilePurpose;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import com.example.fitlink.workinghours.model.DeliveryMode;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CoachServiceImpl implements CoachService {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final CoachProfileRepository coachProfileRepository;
    private final CoachTrainingHistoryRepository trainingHistoryRepository;
    private final CoachTrainingHistoryWriter trainingHistoryWriter;
    private final GymRepository gymRepository;
    private final SpecialtyRepository    specialtyRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final CoachPackageRepository coachPackageRepository;
    private final SessionTypeRepository sessionTypeRepository;
    private final CoachSessionPricingRepository coachSessionPricingRepository;
    private final GymSessionPricingRepository gymSessionPricingRepository;
    private final SessionPricingResolver      sessionPricing;
    private final com.example.fitlink.file.service.FileStorageService files;

    @Override
    @Transactional(readOnly = true)
    public CoachProfileResponse getByCoachProfileId(Long coachProfileId) {
        CoachProfile coach = findCoach(coachProfileId);
        // A client opening a suspended or unapproved coach by link finds nobody.
        com.example.fitlink.common.util.Discoverability.requireVisible(coach);
        return toResponse(coach);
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
    public List<CoachProfileResponse> search(String search, String city, Long specialtyId, boolean onlineOnly,
            BigDecimal minRating, boolean availableOnly, NearbyQuery nearby) {
        String trimmed = search == null ? "" : search.trim();
        String namePattern = trimmed.toLowerCase() + "%";
        String trimmedCity = city == null ? "" : city.trim();
        String cityPattern = trimmedCity.isEmpty() ? null : "%" + trimmedCity.toLowerCase() + "%";
        return located(coachProfileRepository
                .search(trimmed, namePattern, cityPattern, specialtyId, onlineOnly)
                .stream()
                .filter(c -> minRating == null
                        || (c.getAverageRating() != null && c.getAverageRating().compareTo(minRating) >= 0))
                .filter(c -> !availableOnly || hasUpcomingOpenSlot(c.getId()))
                .sorted(Comparator.comparing(c -> c.getUser().getFullName()))
                .toList(), nearby);
    }

    /** Location runs last, over what every other filter kept — see NearbyQuery. */
    private List<CoachProfileResponse> located(List<CoachProfile> coaches, NearbyQuery nearby) {
        return nearby.apply(coaches, ProviderLocations::of).stream()
                .map(r -> toResponse(r.item()).withDistance(r.distanceKm()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> listByGym(Long gymId) {
        // The gym's own roster keeps everyone; anyone else sees only coaches
        // they could find anyway (Discoverability).
        return coachProfileRepository.findByAffiliatedGymId(gymId)
                .stream()
                .filter(com.example.fitlink.common.util.Discoverability::mayView)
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
        coach.setExperienceDescription(request.experienceDescription());
        coach.setCity(request.city());
        coach.setBlockJobOffers(request.blockJobOffers());
        coach.setMinNoticeHours(request.minNoticeHours());
        // Null-guarded unlike the fields above: the photo is uploaded from its
        // own control, so the profile form's save must not wipe it by omitting
        // it from the payload.
        if (request.photoImage() != null
                && !files.isUnchanged(coach.getPhotoFile(), coach.getPhotoImage(), request.photoImage())) {
            coach.setPhotoFile(files.replace(coach.getPhotoFile(), coach.getPhotoImage(),
                    request.photoImage(), FilePurpose.COACH_PHOTO, coach.getUser().getId()));
            coach.setPhotoImage(null);
        }

        // Replace-all, and only when the caller sent a list — the photo-upload
        // path posts the rest of the form without one and must not wipe it.
        if (request.trainingHistory() != null) {
            trainingHistoryWriter.replace(coach, request.trainingHistory());
        }
        // Recomputed either way: entries could have changed, and a stale
        // experienceYears is worse than none since search ranks on it.
        coach.setExperienceYears(trainingHistoryWriter.recomputeExperienceYears(coachProfileId));

        return toResponse(coachProfileRepository.save(coach));
    }

    /** gymName carries the display name on the way out, whichever source it came
     *  from — the client shouldn't have to resolve a gym id to show a row. */
    private static TrainingHistoryEntry toHistoryEntry(CoachTrainingHistory h) {
        return new TrainingHistoryEntry(
                h.getId(),
                h.getGym() != null ? h.getGym().getId() : null,
                h.getGym() != null ? h.getGym().getBusinessName() : h.getGymName(),
                h.getStartYear(),
                h.getEndYear());
    }

    /**
     * The coach setting (or clearing, with both null) their own fixed
     * location. The only write path for a coach's coordinates; discovery
     * requests carry a client's position but never reach here.
     */
    @Override
    @Transactional
    public CoachProfileResponse updateLocation(Long coachProfileId, LocationRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        GeoPoint at = GeoPoint.ofNullable(request.latitude(), request.longitude());
        coach.setLatitude(at == null ? null : at.latitude());
        coach.setLongitude(at == null ? null : at.longitude());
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
        coach.setGymRevenueSharePercentage(null);
        return toResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional
    public CoachProfileResponse setSessionShare(Long gymId, Long coachProfileId,
                                                SetCoachSessionShareRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        if (coach.getAffiliatedGym() == null || !coach.getAffiliatedGym().getId().equals(gymId)) {
            throw new ConflictException("This coach is not affiliated with your gym.");
        }
        BigDecimal coachShare = request.coachSharePercentage();
        if (coachShare == null
                || coachShare.compareTo(BigDecimal.ZERO) < 0
                || coachShare.compareTo(ONE_HUNDRED) > 0) {
            throw new IllegalArgumentException("The coach's share must be between 0 and 100 percent.");
        }

        // Persisted as the gym's cut — that is the direction PaymentServiceImpl
        // splits by — so the UI's "coach keeps 60%" becomes a 40% gym share.
        coach.setGymRevenueSharePercentage(ONE_HUNDRED.subtract(coachShare));
        return toResponse(coachProfileRepository.save(coach));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachProfileResponse> recommend(Long clientProfileId, BigDecimal minRating,
            Boolean availableOnly, String search, String cityFilter, Long specialtyId, Boolean onlineOnly,
            String packageType, Integer packageValue,
            BigDecimal packageMinPrice, BigDecimal packageMaxPrice, NearbyQuery nearby) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));

        Set<Long> goalIds = client.getFitnessGoals() == null ? Set.of() :
                client.getFitnessGoals().stream().map(Specialty::getId).collect(Collectors.toSet());
        String clientCity = client.getCity();

        // Only resolve the "Individual Session" SessionType once (not per
        // coach) when the client is filtering by it.
        Long individualSessionTypeId = "INDIVIDUAL_SESSION".equals(packageType)
                ? sessionPricing.sessionTypeId()
                : null;

        // Hard filters: approval status, name/city text, specialty, online-only
        // (reusing the same query the plain /search endpoint uses), plus
        // availability, which stays a strict on/off gate since "closest to
        // farthest" doesn't meaningfully apply to a boolean.
        String trimmed = search == null ? "" : search.trim();
        String lower = trimmed.toLowerCase();
        String trimmedCityFilter = cityFilter == null ? "" : cityFilter.trim();
        String cityFilterPattern = trimmedCityFilter.isEmpty() ? null : "%" + trimmedCityFilter.toLowerCase() + "%";
        List<CoachProfile> candidates = coachProfileRepository
                .search(trimmed, lower + "%", cityFilterPattern, specialtyId, Boolean.TRUE.equals(onlineOnly));

        return withDiscoveryFacts(candidates, located(candidates.stream()
                // "Pick for you" honours the client's chosen specialties: once
                // they have picked any, only coaches who actually cover at least
                // one are recommended — ranking alone still surfaced unrelated
                // coaches at the bottom of a list the client asked to be about
                // their goals. A client who picked none gets everyone, since
                // there is nothing to narrow by.
                .filter(c -> goalIds.isEmpty() || coversAnyGoal(c, goalIds))
                .filter(c -> !Boolean.TRUE.equals(availableOnly) || hasUpcomingOpenSlot(c.getId()))
                // Hard cutoff: a coach rated below the chosen minimum is excluded
                // entirely, not just ranked lower.
                .filter(c -> minRating == null
                        || (c.getAverageRating() != null && c.getAverageRating().compareTo(minRating) >= 0))
                // Hard filter: once a package type is chosen, only coaches who
                // actually offer that kind of package (or individual-session
                // pricing) show up at all.
                .filter(c -> packageType == null || offersPackageType(c, packageType, individualSessionTypeId))
                // Hard cutoff: a minimum price is a floor, not a preference — a
                // coach whose every matching price sits below it is dropped
                // rather than merely ranked lower.
                .filter(c -> packageType == null || packageMinPrice == null
                        || meetsMinPrice(c, packageType, packageMinPrice, individualSessionTypeId))
                .sorted(Comparator.comparingDouble((CoachProfile c) -> matchScore(
                        c, goalIds, clientCity, minRating, packageType, packageValue,
                        packageMinPrice, packageMaxPrice, individualSessionTypeId)).reversed())
                .toList(),
                // With sort=distance the match order survives as the tie-break
                // (a stable sort) and for coaches with no location.
                nearby));
    }

    /**
     * Adds what a client's Explore card shows beyond the profile: the cheapest
     * one-to-one price they can buy, and whether there is an open slot later
     * today. Two batched lookups for the whole list, not per coach.
     */
    private List<CoachProfileResponse> withDiscoveryFacts(List<CoachProfile> coaches,
            List<CoachProfileResponse> rows) {
        if (rows.isEmpty()) return rows;
        Map<Long, CoachProfile> byId = coaches.stream()
                .collect(Collectors.toMap(CoachProfile::getId, c -> c, (a, b) -> a));
        List<Long> ids = rows.stream().map(CoachProfileResponse::id).toList();

        Long inPersonType = sessionPricing.sessionTypeIdFor(DeliveryMode.IN_PERSON);
        Long onlineType = sessionPricing.sessionTypeIdFor(DeliveryMode.ONLINE);
        List<Long> typeIds = java.util.stream.Stream.of(inPersonType, onlineType)
                .filter(java.util.Objects::nonNull).toList();

        // coachId -> typeId -> price, and gymId -> typeId -> price (the fallback
        // for a gym coach, as in SessionPricingResolver.resolve).
        Map<Long, Map<Long, BigDecimal>> coachPrices = new java.util.HashMap<>();
        Map<Long, Map<Long, BigDecimal>> gymPrices = new java.util.HashMap<>();
        if (!typeIds.isEmpty()) {
            coachSessionPricingRepository.findByCoachIdInAndSessionTypeIdIn(ids, typeIds).forEach(p ->
                    coachPrices.computeIfAbsent(p.getCoach().getId(), k -> new java.util.HashMap<>())
                            .put(p.getSessionType().getId(), p.getPriceEgp()));
            List<Long> gymIds = ids.stream().map(byId::get)
                    .filter(c -> c != null && c.getAffiliatedGym() != null)
                    .map(c -> c.getAffiliatedGym().getId()).distinct().toList();
            if (!gymIds.isEmpty()) {
                gymSessionPricingRepository.findByGymIdInAndSessionTypeIdIn(gymIds, typeIds).forEach(p ->
                        gymPrices.computeIfAbsent(p.getGym().getId(), k -> new java.util.HashMap<>())
                                .put(p.getSessionType().getId(), p.getPriceEgp()));
            }
        }

        Set<Long> openToday = Set.copyOf(availabilitySlotRepository
                .findCoachIdsWithOpenSlotOn(ids, LocalDate.now(), LocalTime.now()));

        return rows.stream().map(r -> {
            CoachProfile c = byId.get(r.id());
            BigDecimal from = null;
            if (c != null) {
                Long gymId = c.getAffiliatedGym() == null ? null : c.getAffiliatedGym().getId();
                // Only modes the client can actually buy today count.
                if (!r.inPersonPaused()) from = lower(from, priceOf(coachPrices, gymPrices, c.getId(), gymId, inPersonType));
                if (Boolean.TRUE.equals(c.getOffersOnline())) from = lower(from, priceOf(coachPrices, gymPrices, c.getId(), gymId, onlineType));
            }
            return r.withDiscovery(from, openToday.contains(r.id()));
        }).toList();
    }

    private static BigDecimal priceOf(Map<Long, Map<Long, BigDecimal>> coachPrices,
            Map<Long, Map<Long, BigDecimal>> gymPrices, Long coachId, Long gymId, Long typeId) {
        if (typeId == null) return null;
        BigDecimal own = coachPrices.getOrDefault(coachId, Map.of()).get(typeId);
        if (own != null) return own;
        return gymId == null ? null : gymPrices.getOrDefault(gymId, Map.of()).get(typeId);
    }

    private static BigDecimal lower(BigDecimal a, BigDecimal b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.min(b);
    }

    /** Whether this coach lists at least one of the client's fitness goals. */
    private boolean coversAnyGoal(CoachProfile coach, Set<Long> goalIds) {
        return coach.getSpecialties() != null
                && coach.getSpecialties().stream().anyMatch(s -> goalIds.contains(s.getId()));
    }

    /** True when at least one of this coach's prices for the chosen type reaches
     *  the client's minimum. An unpriced coach can't meet a floor, so is dropped. */
    private boolean meetsMinPrice(CoachProfile coach, String packageType,
            BigDecimal minPrice, Long individualSessionTypeId) {
        if ("INDIVIDUAL_SESSION".equals(packageType)) {
            BigDecimal price = resolveIndividualSessionPrice(coach, individualSessionTypeId);
            return price != null && price.compareTo(minPrice) >= 0;
        }
        return coachPackageRepository.findActiveByCoachId(coach.getId()).stream()
                .filter(p -> packageType.equals(p.getPackageType().name()))
                .anyMatch(p -> p.getPrice() != null && p.getPrice().compareTo(minPrice) >= 0);
    }

    private boolean offersPackageType(CoachProfile coach, String packageType, Long individualSessionTypeId) {
        if ("INDIVIDUAL_SESSION".equals(packageType)) {
            return individualSessionTypeId != null
                    && resolveIndividualSessionPrice(coach, individualSessionTypeId) != null;
        }
        return coachPackageRepository.findActiveByCoachId(coach.getId()).stream()
                .anyMatch(p -> packageType.equals(p.getPackageType().name()));
    }

    /** A coach's effective individual-session price: their own configured
     *  price, or - if they're gym-affiliated (gym-affiliated coaches don't
     *  set their own individual price, see Availability.tsx/SessionTypeServiceImpl) -
     *  their gym's blanket price for that session type. Without this
     *  fallback, gym-affiliated coaches could never appear in individual-
     *  session search results even once their gym has priced it. */
    private BigDecimal resolveIndividualSessionPrice(CoachProfile coach, Long individualSessionTypeId) {
        return sessionPricing.resolve(coach, individualSessionTypeId);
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
                        coach, individualSessionTypeId, packageMinPrice, packageMaxPrice);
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

    private double individualSessionPriceDistance(CoachProfile coach, Long sessionTypeId,
            BigDecimal minPrice, BigDecimal maxPrice) {
        if (sessionTypeId == null) return NO_MATCH_PENALTY;
        BigDecimal price = resolveIndividualSessionPrice(coach, sessionTypeId);
        return price == null ? NO_MATCH_PENALTY : priceBandDistance(price, minPrice, maxPrice);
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
        GeoPoint location = ProviderLocations.of(coach);

        return new CoachProfileResponse(
                coach.getId(),
                coach.getUser().getId(),
                coach.getUser().getFullName(),
                coach.getBio(),
                files.urlOrInline(coach.getPhotoFile(), coach.getPhotoImage()),
                coach.getExperienceYears(),
                trainingHistoryRepository.findByCoachId(coach.getId()).stream()
                        .map(CoachServiceImpl::toHistoryEntry).toList(),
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
                com.example.fitlink.common.util.SuspensionGate.inPersonPaused(coach),
                location == null ? null : location.latitude(),
                location == null ? null : location.longitude(),
                location != null && ProviderLocations.ownOf(coach) == null,
                null,
                null,
                null,
                coach.getCreatedAt()
        );
    }
}
