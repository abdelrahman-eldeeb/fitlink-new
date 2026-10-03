package com.example.fitlink.pkg.service;

import com.example.fitlink.auth.web.GymActing;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.pkg.dto.PackageDtos.CoachPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CreateCoachPackageRequest;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.CoachPackageRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CoachPackageServiceImpl implements CoachPackageService {

    private final CoachPackageRepository coachPackageRepository;
    private final com.example.fitlink.pkg.repository.ClientPackageRepository clientPackageRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final com.example.fitlink.certification.service.NutritionEligibility nutritionEligibility;

    @Override
    @Transactional
    public CoachPackageResponse create(Long coachProfileId, CreateCoachPackageRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        PackageDelivery delivery = requestedDelivery(request);

        // The coach's own route. A gym reaches it too (its allowlist covers
        // "packages" for the list), but a gym places in-person packages through
        // createForGymCoach, and online ones are the coach's alone (owner,
        // 2026-10-03) — which is all this route accepts for an affiliated coach.
        if (GymActing.isGymManager()) {
            throw new ConflictException(GymActing.ONLINE_IS_COACHS);
        }

        // Gym-affiliated coaches only place their own online packages — in-person
        // packages are placed by the gym instead (see createForGymCoach below).
        if (coach.getAffiliatedGym() != null && delivery != PackageDelivery.ONLINE) {
            throw new ConflictException(delivery == PackageDelivery.BOTH
                    // Not a restriction for its own sake: half of a BOTH package
                    // would be the gym's in-person business on the gym's revenue
                    // share and half the coach's own online business, with no
                    // answer to who sold it or how a session splits.
                    ? "A package covering both formats is only available to independent coaches. "
                      + "Your in-person packages are placed by your gym, so an online-only package "
                      + "is what you can add here."
                    : "Your gym places in-person packages on your behalf. You can only add online packages here.");
        }

        return toResponse(save(coach, request, delivery));
    }

    @Override
    @Transactional
    public CoachPackageResponse createForGymCoach(Long gymId, Long coachProfileId, CreateCoachPackageRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        if (coach.getAffiliatedGym() == null || !coach.getAffiliatedGym().getId().equals(gymId)) {
            throw new ConflictException("This coach is not affiliated with your gym.");
        }

        // Online packages are always placed by the coach themselves, never the
        // gym — and BOTH is not available to an affiliated coach at all, so a
        // gym-placed package is in-person, whatever the request said.
        return toResponse(save(coach, request, PackageDelivery.IN_PERSON));
    }

    /**
     * What the caller asked for, tolerating a client that still sends the old
     * boolean.
     *
     * <p>{@code deliveryMode} wins when present. {@code isOnline} is the
     * fallback and cannot express BOTH, which is the whole reason it was
     * replaced — a request carrying only the boolean gets the two-state answer
     * it asked its question in.
     */
    private static PackageDelivery requestedDelivery(CreateCoachPackageRequest request) {
        if (request.deliveryMode() != null && !request.deliveryMode().isBlank()) {
            try {
                return PackageDelivery.valueOf(request.deliveryMode().trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ConflictException(
                        "Delivery mode must be IN_PERSON, ONLINE or BOTH.");
            }
        }
        return Boolean.TRUE.equals(request.isOnline())
                ? PackageDelivery.ONLINE : PackageDelivery.IN_PERSON;
    }

    private CoachPackage save(CoachProfile coach, CreateCoachPackageRequest request,
                              PackageDelivery delivery) {
        // Both entry points land here — the coach's own online packages and the
        // ones their gym places for them.
        ApprovalGate.requireApproved(coach, "sell packages");

        // Checked on the coach, not on whoever is placing the package: a gym
        // cannot grant its coach a qualification the coach does not hold.
        boolean includesDietPlan = Boolean.TRUE.equals(request.includesDietPlan());
        if (includesDietPlan) {
            nutritionEligibility.requireApproved(coach.getId(),
                    "sell packages that include a diet plan");
        }
        PackageType type = PackageType.valueOf(request.packageType());
        // Online coaching sells as either shape now: a period of access, or a
        // bundle of sessions. The session tally is what makes an online package
        // comparable to an in-person one on price, so refusing it was costing
        // coaches the sale rather than protecting anything.
        if (type == PackageType.SESSION_COUNT && request.sessionCount() == null) {
            throw new BadRequestException("Session count is required for a session-count package.");
        }
        if (type == PackageType.TIME_BASED && request.durationDays() == null) {
            throw new BadRequestException("Duration in days is required for a time-based package.");
        }

        return coachPackageRepository.save(CoachPackage.builder()
                .coach(coach)
                .name(request.name())
                .packageType(type)
                .sessionCount(type == PackageType.SESSION_COUNT ? request.sessionCount() : null)
                .durationDays(type == PackageType.TIME_BASED ? request.durationDays() : null)
                .price(request.price())
                .deliveryMode(delivery)
                .includesDietPlan(includesDietPlan)
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachPackageResponse> listForCoach(Long coachProfileId) {
        return coachPackageRepository.findByCoachId(coachProfileId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoachPackageResponse> listGymUsePackages(Long gymId) {
        // Nobody is offered a suspended or unapproved coach's packages; the
        // gym's own screens still list them (Discoverability).
        return coachPackageRepository.findActiveInPersonByGymId(gymId).stream()
                .filter(p -> com.example.fitlink.common.util.Discoverability.mayView(p.getCoach()))
                .map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public CoachPackageResponse deactivate(Long packageId) {
        CoachPackage pkg = coachPackageRepository.findById(packageId)
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + packageId));
        pkg.setIsActive(false);
        return toResponse(coachPackageRepository.save(pkg));
    }

    /**
     * Back on sale. Deactivating is a pause, not a delete — the row and its
     * purchase history stay, so bringing it back is just flipping the flag.
     */
    @Override
    @Transactional
    public CoachPackageResponse reactivate(Long packageId) {
        CoachPackage pkg = coachPackageRepository.findById(packageId)
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + packageId));
        pkg.setIsActive(true);
        return toResponse(coachPackageRepository.save(pkg));
    }

    /**
     * The counterpart to deactivate, for a package that never sold — a mistake
     * or an offer that never ran. A bought package can't go: the client's
     * purchase reads its type, session count and price back off this row for as
     * long as their credit lasts, so deleting it would strand them mid-package.
     */
    @Override
    @Transactional
    public void delete(Long packageId) {
        CoachPackage pkg = coachPackageRepository.findById(packageId)
                .orElseThrow(() -> new ResourceNotFoundException("Package not found: " + packageId));

        long sold = clientPackageRepository.countByCoachPackageId(packageId);
        if (sold > 0) {
            throw new ConflictException(
                    sold + (sold == 1 ? " client has" : " clients have") + " bought this package, so it"
                    + " can't be deleted. Deactivate it instead — it stops being sold and theirs"
                    + " keeps working.");
        }
        coachPackageRepository.delete(pkg);
    }

    private CoachPackageResponse toResponse(CoachPackage p) {
        return new CoachPackageResponse(
                p.getId(),
                p.getCoach().getId(),
                p.getName(),
                p.getPackageType().name(),
                p.getSessionCount(),
                p.getDurationDays(),
                p.getPrice(),
                p.getDeliveryMode().name(),
                p.getDeliveryMode().isOnlineOnly(),
                p.getIsActive(),
                p.getIncludesDietPlan()
        );
    }
}
