package com.example.fitlink.nutrition.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.nutrition.dto.NutritionDtos.CreateDietPlanRequestRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietDayResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.ReuseDietPlanRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.SaveOwnDietPlanRequest;
import com.example.fitlink.nutrition.model.DietPlan;
import com.example.fitlink.nutrition.model.DietPlanBucket;
import com.example.fitlink.nutrition.model.DietPlanRequest;
import com.example.fitlink.nutrition.model.DietPlanRequestStatus;
import com.example.fitlink.nutrition.model.DietPlanSource;
import com.example.fitlink.nutrition.repository.DietPlanRepository;
import com.example.fitlink.nutrition.repository.DietPlanRequestRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The client's half of diet plans: their own food logs, and asking a coach for
 * a plan on a day a diet-plan package covers.
 *
 * <p>A day holds one plan, whoever wrote it. The consequences of that run
 * through most of this class — logging your own food on a day your coach has
 * already written for is refused rather than silently overwriting them, and a
 * day with a request outstanding is treated as spoken for.
 */
@Service
@RequiredArgsConstructor
public class ClientDietPlanServiceImpl implements ClientDietPlanService {

    private final DietPlanRepository dietPlanRepository;
    private final DietPlanRequestRepository requestRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final DietPackageEligibility eligibility;
    private final DietPlanMapper mapper;
    private final com.example.fitlink.common.notification.NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public List<DietPlanResponse> listPlans(Long clientProfileId) {
        LocalDate today = LocalDate.now();
        return dietPlanRepository.findByClientId(clientProfileId).stream()
                .map(p -> mapper.toResponse(p, today))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DietDayResponse getDay(Long clientProfileId, LocalDate planDate) {
        DietPlanResponse plan = dietPlanRepository.findByClientIdAndPlanDate(clientProfileId, planDate)
                .map(mapper::toResponse)
                .orElse(null);

        DietPlanRequestResponse pending = requestRepository
                .findLiveByClientIdAndPlanDate(clientProfileId, planDate)
                .filter(r -> r.getStatus() == DietPlanRequestStatus.PENDING)
                .map(mapper::toResponse)
                .orElse(null);

        DietPackageEligibility.Result result = eligibility.evaluate(clientProfileId, planDate);

        // A day that is already spoken for isn't blocked by the package rules —
        // it's blocked by itself, and saying so is more use than repeating that
        // the package is fine.
        String blockedReason = result.eligible() ? null : result.reason();
        DietPackageEligibility.Blocked blocked = result.eligible() ? null : result.blocked();
        if (plan != null) {
            blockedReason = "You already have a plan for this day.";
            blocked = DietPackageEligibility.Blocked.ALREADY_HAS_ONE;
        } else if (pending != null) {
            blockedReason = "You've already asked your coach for a plan for this day.";
            blocked = DietPackageEligibility.Blocked.ALREADY_ASKED;
        }

        ClientPackage pkg = result.pkg();
        return new DietDayResponse(
                planDate,
                plan,
                pending,
                pkg != null ? pkg.getId() : null,
                pkg != null ? pkg.getCoach().getUser().getFullName() : null,
                pkg != null ? pkg.getCoach().getId() : null,
                blockedReason,
                blocked != null ? blocked.name() : null);
    }

    @Override
    @Transactional
    public DietPlanResponse markCompleted(Long clientProfileId, Long planId) {
        DietPlan plan = findOwnedPlan(clientProfileId, planId);
        DietPlanBucket bucket = plan.bucket();

        if (bucket == DietPlanBucket.COMPLETED) {
            throw new ConflictException("This day is already marked complete.");
        }
        if (bucket == DietPlanBucket.UNUSED) {
            throw new ConflictException("This day has passed. Plans that weren't marked complete on"
                    + " the day stay unused — you can still copy this one onto another day.");
        }
        // "I followed it" is not something that can be said in advance.
        if (plan.getPlanDate().isAfter(LocalDate.now())) {
            throw new ConflictException("You can mark this complete on the day itself.");
        }

        plan.setCompletedAt(LocalDateTime.now());
        plan.setUpdatedAt(LocalDateTime.now());
        return mapper.toResponse(dietPlanRepository.save(plan));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DietPlanRequestResponse> listRequests(Long clientProfileId) {
        return requestRepository.findByClientId(clientProfileId).stream().map(mapper::toResponse).toList();
    }

    @Override
    @Transactional
    public DietPlanRequestResponse requestCoachPlan(Long clientProfileId,
                                                    CreateDietPlanRequestRequest request) {
        LocalDate planDate = request.planDate();
        if (planDate == null) throw new ConflictException("Pick the day you want a plan for.");

        ClientPackage pkg = eligibility.require(clientProfileId, planDate, null,
                request.clientPackageId(), DietPackageEligibility.Ask.DIET_PLAN);

        if (dietPlanRepository.findByClientIdAndPlanDate(clientProfileId, planDate).isPresent()) {
            throw new ConflictException("You already have a plan for this day.");
        }
        requestRepository.findLiveByClientIdAndPlanDate(clientProfileId, planDate)
                .ifPresent(r -> {
                    throw new ConflictException("You've already asked for a plan for this day.");
                });

        ClientProfile client = findClient(clientProfileId);
        DietPlanRequest saved = requestRepository.save(DietPlanRequest.builder()
                .client(client)
                .coach(pkg.getCoach())
                .clientPackage(pkg)
                .planDate(planDate)
                .status(DietPlanRequestStatus.PENDING)
                .note(request.note())
                .build());

        // Without this the request sits in a screen the coach has no reason to
        // open — nothing else on their side changes when one arrives.
        notificationService.notify(pkg.getCoach().getUser().getId(),
                "Diet plan requested",
                client.getUser().getFullName() + " asked you for a diet plan for " + planDate + ".",
                "diet.requested", java.util.Map.of("client", String.valueOf(client.getUser().getFullName()), "date", String.valueOf(planDate)));

        return mapper.toResponse(saved);
    }

    @Override
    @Transactional
    public void cancelRequest(Long clientProfileId, Long requestId) {
        DietPlanRequest req = requestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Request not found: " + requestId));
        if (!req.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This request doesn't belong to you.");
        }
        if (req.getStatus() != DietPlanRequestStatus.PENDING) {
            throw new ConflictException("Only a request your coach hasn't answered yet can be cancelled.");
        }
        // Deleted rather than marked cancelled: the partial unique index treats
        // anything other than DECLINED as live, and a cancelled row left behind
        // would block the client from ever asking for that day again.
        requestRepository.delete(req);
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private ClientProfile findClient(Long id) {
        return clientProfileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + id));
    }

    private DietPlan findOwnedPlan(Long clientProfileId, Long planId) {
        DietPlan plan = dietPlanRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Diet plan not found: " + planId));
        if (!plan.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This diet plan doesn't belong to you.");
        }
        return plan;
    }

    /** A day is identifiable by its date alone, so an untitled log gets one
     *  rather than forcing the client to name their lunch. */
    private String defaultTitle(String title, LocalDate planDate) {
        return (title == null || title.isBlank()) ? "Food log — " + planDate : title.trim();
    }
}
