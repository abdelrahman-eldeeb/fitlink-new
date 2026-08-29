package com.example.fitlink.nutrition.service;

import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.nutrition.dto.NutritionDtos.DeclineDietPlanRequestRequest;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.SaveCoachDietPlanRequest;
import com.example.fitlink.nutrition.model.DietPlan;
import com.example.fitlink.nutrition.model.DietPlanBucket;
import com.example.fitlink.nutrition.model.DietPlanRequest;
import com.example.fitlink.nutrition.model.DietPlanRequestStatus;
import com.example.fitlink.nutrition.model.DietPlanSource;
import com.example.fitlink.nutrition.repository.DietPlanRepository;
import com.example.fitlink.nutrition.repository.DietPlanRequestRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The coach's half: answering requests for a diet plan, and writing the plans
 * themselves.
 *
 * <p>Every write re-checks the nutrition certificate. It was checked once when
 * the package went on sale, but admin can revoke a document at any time, and a
 * coach whose certificate has been pulled must stop writing nutrition advice
 * immediately — not when their last package expires.
 */
@Service
@RequiredArgsConstructor
public class CoachDietPlanServiceImpl implements CoachDietPlanService {

    private final DietPlanRepository dietPlanRepository;
    private final DietPlanRequestRepository requestRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final DietPackageEligibility eligibility;
    private final NutritionEligibility nutritionEligibility;
    private final DietPlanMapper mapper;
    private final com.example.fitlink.common.notification.NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public List<DietPlanRequestResponse> listRequests(Long coachProfileId, boolean pendingOnly) {
        List<DietPlanRequest> requests = pendingOnly
                ? requestRepository.findByCoachIdAndStatus(coachProfileId, DietPlanRequestStatus.PENDING)
                : requestRepository.findByCoachId(coachProfileId);
        return requests.stream().map(mapper::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DietPlanResponse> listPlans(Long coachProfileId, Long clientProfileId) {
        LocalDate today = LocalDate.now();
        List<DietPlan> plans = clientProfileId == null
                ? dietPlanRepository.findByCoachId(coachProfileId)
                : dietPlanRepository.findByCoachIdAndClientId(coachProfileId, clientProfileId);
        return plans.stream().map(p -> mapper.toResponse(p, today)).toList();
    }

    @Override
    @Transactional
    public DietPlanResponse savePlan(Long coachProfileId, SaveCoachDietPlanRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        ApprovalGate.requireApproved(coach, "write diet plans");
        nutritionEligibility.requireApproved(coachProfileId, "write diet plans");

        LocalDate planDate = request.planDate();
        if (planDate == null) throw new ConflictException("Pick the day this plan is for.");
        // A plan written for a day already gone would be born unused — the
        // client could never mark it complete.
        if (planDate.isBefore(LocalDate.now())) {
            throw new ConflictException("You can only write a plan for today or a day still to come.");
        }
        if (request.clientProfileId() == null) {
            throw new ConflictException("Pick the client this plan is for.");
        }
        ClientProfile client = findClient(request.clientProfileId());

        // An open request already names the package it draws on, so answering
        // one spends exactly what the client asked against; writing unprompted
        // falls back to whichever of this coach's packages the client holds.
        Optional<DietPlanRequest> open = requestRepository
                .findLiveByClientIdAndPlanDate(client.getId(), planDate)
                .filter(r -> r.getStatus() == DietPlanRequestStatus.PENDING)
                .filter(r -> r.getCoach().getId().equals(coachProfileId));
        ClientPackage pkg = open.map(DietPlanRequest::getClientPackage)
                .orElseGet(() -> eligibility.require(client.getId(), planDate, coachProfileId));

        Optional<DietPlan> existingPlan = dietPlanRepository
                .findByClientIdAndPlanDate(client.getId(), planDate)
                .map(existing -> requireRewritable(existing, coachProfileId));

        // One new plan per client per calendar day. Rewriting the plan already
        // written is free — the cap is on how often a coach may start a new
        // one, not on getting it right. Resets at local midnight rather than
        // 24 hours after the last write, so "today's plan" means the same
        // thing to the coach as it does to the calendar.
        if (existingPlan.isEmpty()) {
            requireDailyAllowance(coachProfileId, client.getId());
        }

        DietPlan plan = existingPlan
                .orElseGet(() -> DietPlan.builder()
                        .client(client)
                        .coach(coach)
                        .clientPackage(pkg)
                        .planDate(planDate)
                        .source(DietPlanSource.COACH)
                        .build());

        plan.setTitle(defaultTitle(request.title(), planDate));
        plan.setNotes(request.notes());
        mapper.replaceItems(plan, request.foodItems());
        plan.setUpdatedAt(LocalDateTime.now());
        DietPlan saved = dietPlanRepository.save(plan);

        open.ifPresent(r -> {
            r.setStatus(DietPlanRequestStatus.FULFILLED);
            r.setRespondedAt(LocalDateTime.now());
            requestRepository.save(r);
        });

        // The client asked for this and has been waiting on it; a plan that
        // appears silently is one they only find by going to look.
        notificationService.notify(client.getUser().getId(),
                "Diet plan ready",
                coach.getUser().getFullName() + " wrote your diet plan for " + planDate + ".",
                "diet.planReady", java.util.Map.of("coach", String.valueOf(coach.getUser().getFullName()), "date", String.valueOf(planDate)));

        return mapper.toResponse(saved);
    }

    @Override
    @Transactional
    public DietPlanRequestResponse decline(Long coachProfileId, Long requestId,
                                           DeclineDietPlanRequestRequest request) {
        DietPlanRequest req = requestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Request not found: " + requestId));
        if (!req.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This request wasn't sent to you.");
        }
        if (req.getStatus() != DietPlanRequestStatus.PENDING) {
            throw new ConflictException("This request has already been answered.");
        }
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new ConflictException("Give the client a reason so they know whether to ask again.");
        }
        req.setStatus(DietPlanRequestStatus.DECLINED);
        req.setDeclineReason(request.reason().trim());
        req.setRespondedAt(LocalDateTime.now());

        // Declining frees the day to be asked for again or logged by the client
        // themselves — both of which need them to know it happened.
        notificationService.notify(req.getClient().getUser().getId(),
                "Diet plan declined",
                req.getCoach().getUser().getFullName() + " couldn't write your plan for "
                        + req.getPlanDate() + ": " + req.getDeclineReason(),
                "diet.planDeclined", java.util.Map.of("coach", String.valueOf(req.getCoach().getUser().getFullName()), "date", String.valueOf(req.getPlanDate()), "reason", String.valueOf(req.getDeclineReason())));

        return mapper.toResponse(requestRepository.save(req));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * A day that already has something on it can only be rewritten when it is
     * this coach's own, still upcoming plan. The client's own log is theirs, and
     * a day that has been completed or gone unused is a record of what happened
     * rather than a draft.
     */
    private DietPlan requireRewritable(DietPlan existing, Long coachProfileId) {
        if (existing.getSource() == DietPlanSource.CLIENT) {
            throw new ConflictException("This client has logged their own food for that day.");
        }
        if (existing.getCoach() == null || !existing.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("Another coach already wrote this client's plan for that day.");
        }
        DietPlanBucket bucket = existing.bucket();
        if (bucket == DietPlanBucket.COMPLETED) {
            throw new ConflictException("Your client has already marked that day complete.");
        }
        if (bucket == DietPlanBucket.UNUSED) {
            throw new ConflictException("That day has passed and can no longer be changed.");
        }
        return existing;
    }

    private CoachProfile findCoach(Long id) {
        return coachProfileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + id));
    }

    private ClientProfile findClient(Long id) {
        return clientProfileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + id));
    }

    private String defaultTitle(String title, LocalDate planDate) {
        return (title == null || title.isBlank()) ? "Diet plan — " + planDate : title.trim();
    }

    /**
     * Refuses a second new plan for the same client on the same calendar day.
     *
     * <p>Counted from midnight rather than as a rolling 24 hours: a plan
     * written at 11:59pm frees the allowance one minute later, which is what
     * "once a day" means to the person reading it. The message says when
     * rather than only no, because a coach hitting this has not done anything
     * wrong — they have finished for today.
     */
    private void requireDailyAllowance(Long coachProfileId, Long clientProfileId) {
        LocalDateTime midnight = LocalDate.now().atStartOfDay();
        if (dietPlanRepository.countCreatedByCoachForClientSince(
                coachProfileId, clientProfileId, midnight) > 0) {
            throw new ConflictException(
                    "You've already written a diet plan for this client today."
                    + " You can write the next one after midnight.");
        }
    }
}
