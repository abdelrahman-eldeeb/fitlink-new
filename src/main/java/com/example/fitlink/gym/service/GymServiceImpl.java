package com.example.fitlink.gym.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.geo.GeoPoint;
import com.example.fitlink.common.geo.LocationRequest;
import com.example.fitlink.common.geo.NearbyQuery;
import com.example.fitlink.common.geo.ProviderLocations;
import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.dto.GymDtos.*;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.GoogleAuthService;
import com.example.fitlink.user.service.GoogleTokenVerifier.GoogleIdentity;
import com.example.fitlink.user.service.RegistrationValidator;
import com.example.fitlink.file.model.FilePurpose;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class GymServiceImpl implements GymService {

    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RegistrationValidator registrationValidator;
    private final GoogleAuthService googleAuthService;
    private final com.example.fitlink.file.service.FileStorageService files;
    private final com.example.fitlink.membership.repository.MembershipTierRepository membershipTierRepository;

    @Override
    @Transactional
    public GymResponse registerGym(RegisterGymRequest request) {
        // Same Google hand-off the client and coach signups use — see
        // AuthServiceImpl.verifyGoogleSignup for why the token is
        // re-verified here rather than trusted from the sign-in call.
        GoogleIdentity google = null;
        if (request.googleIdToken() != null && !request.googleIdToken().isBlank()) {
            google = googleAuthService.verifyForRegistration(request.googleIdToken());
            if (request.email() == null
                    || !google.email().equalsIgnoreCase(request.email().trim())) {
                throw new ConflictException(
                        "Sign up with the same email address as the Google account you used.");
            }
        }

        registrationValidator.validate(request.email(), request.password(),
                request.phoneNumber(), request.dateOfBirth(), request.gender(),
                google == null);
        validateGymDetails(request);
        // Range- and pair-checked like the profile pin, before anything is
        // written, so sign-up cannot store a location the pin could not.
        GeoPoint signupLocation = GeoPoint.ofNullable(request.latitude(), request.longitude());

        User manager = userRepository.save(User.builder()
                .googleId(google != null ? google.subject() : null)
                .passwordHash((request.password() == null || request.password().isBlank())
                        ? null : passwordEncoder.encode(request.password()))
                .email(request.email())
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .dateOfBirth(request.dateOfBirth())
                .gender(RegistrationValidator.gender(request.gender()))
                .role(UserRole.GYM_MANAGER)
                .build());

        Gym gym = gymRepository.save(Gym.builder()
                .manager(manager)
                .businessName(request.businessName())
                .registrationNumber(request.registrationNumber().trim())
                .buildingNumber(request.buildingNumber())
                .streetName(request.streetName())
                .area(request.area())
                .address(composeAddress(request))
                .city(request.city())
                .governorate(request.governorate())
                .latitude(signupLocation == null ? null : signupLocation.latitude())
                .longitude(signupLocation == null ? null : signupLocation.longitude())
                .googleMapsUrl(com.example.fitlink.common.validation.MapsLinkPolicy.validate(request.googleMapsUrl()))
                .approvalStatus(ApprovalStatus.PENDING)
                .build());

        if (google != null) googleAuthService.linkVerifiedIdentity(manager, google);
        return toResponse(gym);
    }

    /** Same pattern the sign-up form checks on its gym step. */
    private static final java.util.regex.Pattern REGISTRATION_NUMBER =
            java.util.regex.Pattern.compile("^[A-Za-z0-9/\\-]{3,30}$");

    /**
     * The gym step of sign-up, checked here as well as in the form: admin
     * approval reads the name, registration number and address, and the
     * columns behind the first two are NOT NULL (registration number unique).
     * The messages say "gym", "registration" or "address" so the form can
     * send the manager back to that step.
     */
    private void validateGymDetails(RegisterGymRequest request) {
        if (isBlank(request.businessName()))
            throw new BadRequestException("Your gym's name is required.");
        String reg = request.registrationNumber() == null ? "" : request.registrationNumber().trim();
        if (!REGISTRATION_NUMBER.matcher(reg).matches())
            throw new BadRequestException(
                    "Registration number: letters, digits, / or - only (3-30 characters).");
        if (gymRepository.existsByRegistrationNumber(reg))
            throw new ConflictException("A gym with this registration number is already registered.");
        if (isBlank(request.buildingNumber()) || isBlank(request.streetName()) || isBlank(request.area())
                || isBlank(request.city()) || isBlank(request.governorate()))
            throw new BadRequestException("Fill in the gym's full address.");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    @Transactional(readOnly = true)
    public GymResponse getGym(Long gymId) {
        Gym gym = findGym(gymId);
        // A client opening a suspended or unapproved gym by link finds nothing.
        com.example.fitlink.common.util.Discoverability.requireVisible(gym);
        return toResponse(gym);
    }

    @Override
    @Transactional(readOnly = true)
    public GymResponse getByManagerUserId(Long userId) {
        return toResponse(gymRepository.findByManagerId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No gym found for manager user: " + userId)));
    }

    /**
     * Prefix match on business name; city and classTypeId are independent
     * Refine filters (AND), not folded into the free-text search (OR).
     * Blank search returns all approved gyms.
     */
    @Override
    @Transactional(readOnly = true)
    public List<GymResponse> search(String search, String city, Long classTypeId, NearbyQuery nearby) {
        String trimmed = search == null ? "" : search.trim();
        String namePattern = "%" + trimmed.toLowerCase() + "%";
        String trimmedCity = city == null ? "" : city.trim();
        String cityPattern = trimmedCity.isEmpty() ? null : "%" + trimmedCity.toLowerCase() + "%";
        // Location runs last, over what the other filters kept: it narrows
        // (radius) and reorders (nearest first), never widens.
        return nearby.apply(gymRepository.search(trimmed, namePattern, cityPattern, classTypeId),
                        ProviderLocations::of)
                .stream()
                .map(r -> toResponse(r.item()).withDistance(r.distanceKm()))
                .collect(Collectors.collectingAndThen(Collectors.toList(), this::withMonthlyPrices));
    }

    /**
     * Each gym's cheapest gym-wide membership as a monthly equivalent, for the
     * Explore card's "From EGP … / month". One query for the whole list.
     * Coach-specific tiers are left out: they buy one coach, not the gym.
     */
    private List<GymResponse> withMonthlyPrices(List<GymResponse> rows) {
        if (rows.isEmpty()) return rows;
        java.util.Map<Long, BigDecimal> cheapest = new java.util.HashMap<>();
        membershipTierRepository.findActiveGymWideByGymIds(rows.stream().map(GymResponse::id).toList())
                .forEach(t -> {
                    if (t.getPrice() == null || t.getDurationDays() == null || t.getDurationDays() <= 0) return;
                    BigDecimal monthly = t.getPrice().multiply(BigDecimal.valueOf(30))
                            .divide(BigDecimal.valueOf(t.getDurationDays()), 0, java.math.RoundingMode.CEILING);
                    cheapest.merge(t.getGym().getId(), monthly, BigDecimal::min);
                });
        return rows.stream().map(r -> r.withMonthlyPrice(cheapest.get(r.id()))).toList();
    }

    /**
     * The public, narrow read behind coach sign-up. The same approved-only query
     * as {@link #search}, so it can never list a gym that search would not —
     * only the projection differs.
     */
    @Override
    @Transactional(readOnly = true)
    public List<GymDirectoryEntry> directory(String search) {
        String trimmed = search == null ? "" : search.trim();
        return gymRepository.search(trimmed, "%" + trimmed.toLowerCase() + "%", null, null)
                .stream()
                .map(g -> {
                    GeoPoint at = ProviderLocations.of(g);
                    return new GymDirectoryEntry(g.getId(), g.getBusinessName(), g.getCity(),
                            at == null ? null : at.latitude(), at == null ? null : at.longitude());
                })
                .toList();
    }

    @Override
    @Transactional
    public GymResponse updateGym(Long gymId, UpdateGymRequest request) {
        Gym gym = findGym(gymId);
        if (request.businessName() != null)   gym.setBusinessName(request.businessName());
        if (request.buildingNumber() != null) gym.setBuildingNumber(request.buildingNumber());
        if (request.streetName() != null)     gym.setStreetName(request.streetName());
        if (request.area() != null)           gym.setArea(request.area());
        if (request.city() != null)           gym.setCity(request.city());
        if (request.governorate() != null)    gym.setGovernorate(request.governorate());
        if (request.googleMapsUrl() != null)  gym.setGoogleMapsUrl(
                com.example.fitlink.common.validation.MapsLinkPolicy.validate(request.googleMapsUrl()));
        if (request.bio() != null)            gym.setBio(request.bio());
        if (request.coverImage() != null
                && !files.isUnchanged(gym.getCoverFile(), gym.getCoverImage(), request.coverImage())) {
            gym.setCoverFile(files.replace(gym.getCoverFile(), gym.getCoverImage(),
                    request.coverImage(), FilePurpose.GYM_COVER, gym.getManager().getId()));
            gym.setCoverImage(null);
        }
        if (request.autoAssignCoaches() != null) gym.setAutoAssignCoaches(request.autoAssignCoaches());
        // Keep the legacy display string in step with the structured parts it
        // is derived from, otherwise an address edit leaves `address` stale.
        gym.setAddress(composeAddress(gym.getBuildingNumber(), gym.getStreetName(),
                gym.getArea(), gym.getCity()));
        return toResponse(gymRepository.save(gym));
    }

    /**
     * The gym setting (or clearing, with both null) its own fixed location.
     * The only write path for a gym's coordinates besides sign-up; discovery
     * requests carry a client's position but never reach here.
     */
    @Override
    @Transactional
    public GymResponse updateLocation(Long gymId, LocationRequest request) {
        Gym gym = findGym(gymId);
        GeoPoint at = GeoPoint.ofNullable(request.latitude(), request.longitude());
        gym.setLatitude(at == null ? null : at.latitude());
        gym.setLongitude(at == null ? null : at.longitude());
        return toResponse(gymRepository.save(gym));
    }

    @Override
    @Transactional
    public GymResponse acknowledgeRejection(Long gymId) {
        Gym gym = findGym(gymId);
        gym.setRejectionSeen(true);
        return toResponse(gymRepository.save(gym));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private Gym findGym(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
    }

    private String composeAddress(RegisterGymRequest request) {
        return composeAddress(request.buildingNumber(), request.streetName(),
                request.area(), request.city());
    }

    /**
     * `gyms.address` predates the structured building/street/area columns but is
     * still NOT NULL in the database and is still what GymResponse.address
     * returns, so it has to be derived rather than left unset. Blank parts are
     * skipped so a missing optional field can't produce ", , Alexandria".
     */
    private String composeAddress(String buildingNumber, String streetName,
                                  String area, String city) {
        String composed = Stream.of(buildingNumber, streetName, area, city)
                .filter(part -> part != null && !part.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(", "));
        return composed.isEmpty() ? "—" : composed;
    }

    private GymResponse toResponse(Gym gym) {
        String pendingRejection = (gym.getApprovalStatus() == ApprovalStatus.REJECTED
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
                gym.getBio(),
                files.urlOrInline(gym.getCoverFile(), gym.getCoverImage()),
                gym.getApprovalStatus().name(),
                pendingRejection,
                gym.getAverageRating(),
                gym.getRatingCount(),
                gym.getAutoAssignCoaches(),
                gym.getLatitude(),
                gym.getLongitude(),
                null,
                null
        );
    }
}
