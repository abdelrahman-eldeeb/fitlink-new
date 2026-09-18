package com.example.fitlink.loyalty.service;

import jakarta.validation.Valid;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.SuspensionGate;
import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.gym.repository.GymRepository;
import com.example.fitlink.loyalty.dto.LoyaltyDtos.*;
import com.example.fitlink.loyalty.model.LoyaltyPerk;
import com.example.fitlink.loyalty.model.LoyaltyPerkRedemption;
import com.example.fitlink.loyalty.model.LoyaltyPerkScope;
import com.example.fitlink.loyalty.repository.LoyaltyPerkRedemptionRepository;
import com.example.fitlink.loyalty.repository.LoyaltyPerkRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** US-49a/US-49b/US-50 — admin-configured perk catalog, client redemption
 *  against the shared loyalty_points balance, and per-partner analytics. */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
class LoyaltyPerkServiceImpl {

    private final LoyaltyPerkRepository perkRepository;
    private final LoyaltyPerkRedemptionRepository redemptionRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final GymRepository gymRepository;
    private final com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;

    // ── admin catalog management (US-49b) ────────────────────────────────

    @Transactional
    LoyaltyPerkResponse create(CreateLoyaltyPerkRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw new BadRequestException("Perk name is required.");
        }
        if (request.pointCost() == null || request.pointCost() <= 0) {
            throw new BadRequestException("Point cost must be a positive number.");
        }

        LoyaltyPerkScope scope = LoyaltyPerkScope.valueOf(request.scope());
        CoachProfile coach = null;
        Gym gym = null;

        switch (scope) {
            case PLATFORM -> {
                if (request.coachProfileId() != null || request.gymId() != null) {
                    throw new ConflictException("A PLATFORM-scoped perk cannot target a coach or gym.");
                }
            }
            case COACH -> {
                if (request.coachProfileId() == null || request.gymId() != null) {
                    throw new ConflictException("A COACH-scoped perk requires a coachProfileId and no gymId.");
                }
                coach = coachProfileRepository.findById(request.coachProfileId())
                        .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + request.coachProfileId()));
            }
            case GYM -> {
                if (request.gymId() == null || request.coachProfileId() != null) {
                    throw new ConflictException("A GYM-scoped perk requires a gymId and no coachProfileId.");
                }
                gym = gymRepository.findById(request.gymId())
                        .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + request.gymId()));
            }
        }

        LoyaltyPerk saved = perkRepository.save(LoyaltyPerk.builder()
                .name(name)
                .description(request.description())
                .pointCost(request.pointCost())
                .redemptionLimit(request.redemptionLimit())
                .scope(scope)
                .coach(coach)
                .gym(gym)
                .build());

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    List<LoyaltyPerkResponse> listAll() {
        return perkRepository.findAllOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    LoyaltyPerkResponse toggleActive(Long perkId) {
        LoyaltyPerk perk = findPerk(perkId);
        perk.setIsActive(!perk.getIsActive());
        return toResponse(perkRepository.save(perk));
    }

    // ── client browsing + redemption (US-49a) ────────────────────────────

    @Transactional(readOnly = true)
    List<LoyaltyPerkResponse> listActive() {
        // A suspended partner's perk is off the menu while they are suspended.
        return perkRepository.findActiveOrderByPointCostAsc().stream()
                .filter(p -> !partnerSuspended(p))
                .map(this::toResponse).toList();
    }

    /** The coach or gym a scoped perk is from is suspended (SuspensionGate). */
    private static boolean partnerSuspended(LoyaltyPerk perk) {
        return SuspensionGate.isSuspended(perk.getCoach()) || SuspensionGate.isSuspended(perk.getGym());
    }

    /**
     * §0.2a 4. Two locks, for two separate check-then-act races that were both
     * open here.
     *
     * <ul>
     *   <li>The <b>perk</b> row, because {@code redemptionLimit} is counted and
     *       then acted on, with nothing in the schema to catch the loser — the
     *       same shape as the promo codes in §6u.</li>
     *   <li>The <b>client</b> row, because the points check and the deduction
     *       were a read-modify-write: a client with exactly enough for one perk
     *       could redeem it twice at once and go negative. Points buy real
     *       perks, so this is money-shaped even though it is not money.</li>
     * </ul>
     *
     * <p>Lock order is perk -> client, matching the order the checks are written
     * in. Nothing else locks both.
     */
    @Transactional
    LoyaltyPerkRedemptionResponse redeem(Long perkId, Long clientProfileId) {
        LoyaltyPerk perk = perkRepository.findByIdForUpdate(perkId)
                .orElseThrow(() -> new ResourceNotFoundException("Perk not found: " + perkId));
        if (!Boolean.TRUE.equals(perk.getIsActive())) {
            throw new ConflictException("This perk is no longer available.");
        }
        long redeemedSoFar = redemptionRepository.countByPerkId(perkId);
        if (perk.getRedemptionLimit() != null && redeemedSoFar >= perk.getRedemptionLimit()) {
            throw new ConflictException("This perk's redemption limit has been reached.");
        }

        ClientProfile client = clientProfileRepository.findByIdForUpdate(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
        // Owner rules 2026-09-18: no perk for, or from, a suspended account,
        // and nothing redeemed while the client owes money.
        if (SuspensionGate.isSuspended(client.getUser())) {
            throw new ConflictException("This account is suspended, so its points can't be spent.");
        }
        if (partnerSuspended(perk)) {
            throw new ConflictException("This perk is not available right now.");
        }
        clientDebtGuard.requireNoDebt(clientProfileId);
        if (client.getLoyaltyPoints() < perk.getPointCost()) {
            throw new ConflictException("You don't have enough loyalty points for this perk.");
        }

        client.setLoyaltyPoints(client.getLoyaltyPoints() - perk.getPointCost());
        clientProfileRepository.save(client);

        LoyaltyPerkRedemption redemption = redemptionRepository.save(LoyaltyPerkRedemption.builder()
                .perk(perk)
                .client(client)
                .pointsSpent(perk.getPointCost())
                .build());

        return new LoyaltyPerkRedemptionResponse(
                redemption.getId(), perk.getId(), perk.getName(),
                redemption.getPointsSpent(), redemption.getRedeemedAt());
    }

    @Transactional(readOnly = true)
    List<LoyaltyPerkRedemptionResponse> listRedemptionsForClient(Long clientProfileId) {
        return redemptionRepository.findByClientId(clientProfileId).stream()
                .map(r -> new LoyaltyPerkRedemptionResponse(
                        r.getId(), r.getPerk().getId(), r.getPerk().getName(),
                        r.getPointsSpent(), r.getRedeemedAt()))
                .toList();
    }

    // ── coach/gym analytics (US-50) ───────────────────────────────────────

    @Transactional(readOnly = true)
    List<PerkAnalyticsResponse> analyticsForCoach(Long coachProfileId) {
        return perkRepository.findByCoachId(coachProfileId).stream().map(this::toAnalytics).toList();
    }

    @Transactional(readOnly = true)
    List<PerkAnalyticsResponse> analyticsForGym(Long gymId) {
        return perkRepository.findByGymId(gymId).stream().map(this::toAnalytics).toList();
    }

    private PerkAnalyticsResponse toAnalytics(LoyaltyPerk perk) {
        List<RedeemerResponse> redeemers = redemptionRepository.findByPerkId(perk.getId()).stream()
                .map(r -> new RedeemerResponse(
                        r.getClient().getId(), r.getClient().getUser().getFullName(), r.getRedeemedAt()))
                .toList();
        return new PerkAnalyticsResponse(
                perk.getId(), perk.getName(), perk.getPointCost(), perk.getRedemptionLimit(),
                (long) redeemers.size(), redeemers);
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private LoyaltyPerk findPerk(Long perkId) {
        return perkRepository.findById(perkId)
                .orElseThrow(() -> new ResourceNotFoundException("Loyalty perk not found: " + perkId));
    }

    private LoyaltyPerkResponse toResponse(LoyaltyPerk p) {
        return new LoyaltyPerkResponse(
                p.getId(), p.getName(), p.getDescription(), p.getPointCost(), p.getRedemptionLimit(),
                p.getScope().name(),
                p.getCoach() != null ? p.getCoach().getId() : null,
                p.getCoach() != null ? p.getCoach().getUser().getFullName() : null,
                p.getGym() != null ? p.getGym().getId() : null,
                p.getGym() != null ? p.getGym().getBusinessName() : null,
                p.getIsActive(),
                redemptionRepository.countByPerkId(p.getId()),
                p.getCreatedAt()
        );
    }
}

@RestController
@RequestMapping("/api/admin/loyalty-perks")
@RequiredArgsConstructor
class LoyaltyPerkAdminController {

    private final LoyaltyPerkServiceImpl service;

    @PostMapping
    public ResponseEntity<LoyaltyPerkResponse> create(@Valid @RequestBody CreateLoyaltyPerkRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping
    public ResponseEntity<List<LoyaltyPerkResponse>> listAll() {
        return ResponseEntity.ok(service.listAll());
    }

    @PatchMapping("/{perkId}/toggle")
    public ResponseEntity<LoyaltyPerkResponse> toggleActive(@PathVariable Long perkId) {
        return ResponseEntity.ok(service.toggleActive(perkId));
    }
}

@RestController
@RequiredArgsConstructor
class LoyaltyPerkClientController {

    private final LoyaltyPerkServiceImpl service;
    private final com.example.fitlink.auth.service.SessionOwnership sessionOwnership;

    @GetMapping("/api/loyalty-perks")
    public ResponseEntity<List<LoyaltyPerkResponse>> listActive() {
        return ResponseEntity.ok(service.listActive());
    }

    /**
     * Redeeming spends points, so whose points they are is the whole question.
     *
     * <p>{@code perkId} is a path variable and guarded; the client was not.
     * OwnershipGuard reads path variables only — never a query parameter — so
     * this endpoint had no ownership check at all, and any signed-in account
     * could burn a stranger's balance by putting their id in the URL. The app
     * itself always sent the signed-in client's own id (Perks.tsx reads it from
     * the auth context), which is exactly why nothing looked wrong.
     *
     * <p>The parameter is still accepted so the existing client keeps working;
     * it is now a claim verified against the session rather than an
     * instruction. A request that omits it redeems for the caller.
     */
    @PostMapping("/api/loyalty-perks/{perkId}/redeem")
    public ResponseEntity<LoyaltyPerkRedemptionResponse> redeem(
            @PathVariable Long perkId,
            @RequestParam(required = false) Long clientProfileId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.redeem(perkId, sessionOwnership.requireOwnClientProfile(clientProfileId)));
    }

    @GetMapping("/api/clients/{clientProfileId}/loyalty-redemptions")
    public ResponseEntity<List<LoyaltyPerkRedemptionResponse>> listRedemptionsForClient(
            @PathVariable Long clientProfileId) {
        return ResponseEntity.ok(service.listRedemptionsForClient(clientProfileId));
    }
}

@RestController
@RequiredArgsConstructor
class LoyaltyPerkAnalyticsController {

    private final LoyaltyPerkServiceImpl service;

    @GetMapping("/api/coaches/{coachProfileId}/loyalty-perks/analytics")
    public ResponseEntity<List<PerkAnalyticsResponse>> analyticsForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(service.analyticsForCoach(coachProfileId));
    }

    @GetMapping("/api/gyms/{gymId}/loyalty-perks/analytics")
    public ResponseEntity<List<PerkAnalyticsResponse>> analyticsForGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(service.analyticsForGym(gymId));
    }
}
