package com.example.fitlink.nutrition.service;

import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.nutrition.dto.GroceryDtos.DeclineGroceryListRequestRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.SaveCoachGroceryListRequest;
import com.example.fitlink.nutrition.model.DietPlanBucket;
import com.example.fitlink.nutrition.model.DietPlanRequestStatus;
import com.example.fitlink.nutrition.model.DietPlanSource;
import com.example.fitlink.nutrition.model.GroceryList;
import com.example.fitlink.nutrition.model.GroceryListRequest;
import com.example.fitlink.nutrition.repository.GroceryListRepository;
import com.example.fitlink.nutrition.repository.GroceryListRequestRepository;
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
import java.util.Map;
import java.util.Optional;

/**
 * The coach's half: answering requests for a grocery list, and writing the
 * lists themselves.
 *
 * <p>Every write re-checks the nutrition certificate, for the reason
 * {@link CoachDietPlanServiceImpl} spells out — admin can revoke a document at
 * any time, and telling someone what to buy for their diet is the same advice
 * as telling them what to eat.
 */
@Service
@RequiredArgsConstructor
public class CoachGroceryListServiceImpl implements CoachGroceryListService {

    private final GroceryListRepository listRepository;
    private final GroceryListRequestRepository requestRepository;
    private final CoachProfileRepository coachProfileRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final DietPackageEligibility eligibility;
    private final NutritionEligibility nutritionEligibility;
    private final GroceryListMapper mapper;
    private final NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public List<GroceryListRequestResponse> listRequests(Long coachProfileId, boolean pendingOnly) {
        List<GroceryListRequest> requests = pendingOnly
                ? requestRepository.findByCoachIdAndStatus(coachProfileId, DietPlanRequestStatus.PENDING)
                : requestRepository.findByCoachId(coachProfileId);
        return requests.stream().map(mapper::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroceryListResponse> listLists(Long coachProfileId, Long clientProfileId) {
        LocalDate today = LocalDate.now();
        List<GroceryList> lists = clientProfileId == null
                ? listRepository.findByCoachId(coachProfileId)
                : listRepository.findByCoachIdAndClientId(coachProfileId, clientProfileId);
        return lists.stream().map(l -> mapper.toResponse(l, today)).toList();
    }

    @Override
    @Transactional
    public GroceryListResponse saveList(Long coachProfileId, SaveCoachGroceryListRequest request) {
        CoachProfile coach = findCoach(coachProfileId);
        ApprovalGate.requireApproved(coach, "write grocery lists");
        nutritionEligibility.requireApproved(coachProfileId, "write grocery lists");

        LocalDate listDate = request.listDate();
        if (listDate == null) throw new ConflictException("Pick the day this list is for.");
        // A list written for a day already gone would be born unused — the
        // client could never shop it.
        if (listDate.isBefore(LocalDate.now())) {
            throw new ConflictException("You can only write a list for today or a day still to come.");
        }
        if (request.clientProfileId() == null) {
            throw new ConflictException("Pick the client this list is for.");
        }
        ClientProfile client = findClient(request.clientProfileId());

        // An open request already names the package it draws on, so answering
        // one spends exactly what the client asked against; writing unprompted
        // falls back to whichever of this coach's packages the client holds.
        Optional<GroceryListRequest> open = requestRepository
                .findLiveByClientIdAndListDate(client.getId(), listDate)
                .filter(r -> r.getStatus() == DietPlanRequestStatus.PENDING)
                .filter(r -> r.getCoach().getId().equals(coachProfileId));
        ClientPackage pkg = open.map(GroceryListRequest::getClientPackage)
                .orElseGet(() -> eligibility.require(client.getId(), listDate, coachProfileId,
                        DietPackageEligibility.Ask.GROCERY_LIST));

        Optional<GroceryList> existingList = listRepository
                .findByClientIdAndListDate(client.getId(), listDate)
                .map(existing -> requireRewritable(existing, coachProfileId));

        // One new list per client per calendar day, counted separately from
        // the diet-plan allowance — a coach may write both for the same client
        // on the same day, but not two of either. See the note on
        // requireDailyAllowance in CoachDietPlanServiceImpl.
        if (existingList.isEmpty()) {
            requireDailyAllowance(coachProfileId, client.getId());
        }

        GroceryList list = existingList
                .orElseGet(() -> GroceryList.builder()
                        .client(client)
                        .coach(coach)
                        .clientPackage(pkg)
                        .listDate(listDate)
                        .source(DietPlanSource.COACH)
                        .build());

        list.setTitle(defaultTitle(request.title(), listDate));
        list.setNotes(request.notes());
        // Ticks the client has already made survive a rewrite by item name —
        // see GroceryListMapper#replaceItems. A coach adding one forgotten item
        // must not empty the trolley of everything already bought.
        mapper.replaceItems(list, request.items());
        list.setUpdatedAt(LocalDateTime.now());
        GroceryList saved = listRepository.save(list);

        open.ifPresent(r -> {
            r.setStatus(DietPlanRequestStatus.FULFILLED);
            r.setRespondedAt(LocalDateTime.now());
            requestRepository.save(r);
        });

        // The client asked for this and has been waiting on it; a list that
        // appears silently is one they only find by going to look.
        notificationService.notify(client.getUser().getId(),
                "Grocery list ready",
                coach.getUser().getFullName() + " wrote your grocery list for " + listDate + ".",
                "grocery.listReady",
                Map.of("coach", String.valueOf(coach.getUser().getFullName()),
                        "date", String.valueOf(listDate)));

        return mapper.toResponse(saved);
    }

    @Override
    @Transactional
    public GroceryListRequestResponse decline(Long coachProfileId, Long requestId,
                                              DeclineGroceryListRequestRequest request) {
        GroceryListRequest req = requestRepository.findById(requestId)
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

        // Declining frees the day to be asked for again or written by the client
        // themselves — both of which need them to know it happened.
        notificationService.notify(req.getClient().getUser().getId(),
                "Grocery list declined",
                req.getCoach().getUser().getFullName() + " couldn't write your list for "
                        + req.getListDate() + ": " + req.getDeclineReason(),
                "grocery.listDeclined",
                Map.of("coach", String.valueOf(req.getCoach().getUser().getFullName()),
                        "date", String.valueOf(req.getListDate()),
                        "reason", String.valueOf(req.getDeclineReason())));

        return mapper.toResponse(requestRepository.save(req));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * A day that already has something on it can only be rewritten when it is
     * this coach's own, still upcoming list. The client's own list is theirs,
     * and a day that has been shopped or gone unused is a record of what
     * happened rather than a draft.
     */
    private GroceryList requireRewritable(GroceryList existing, Long coachProfileId) {
        if (existing.getSource() == DietPlanSource.CLIENT) {
            throw new ConflictException("This client has written their own list for that day.");
        }
        if (existing.getCoach() == null || !existing.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("Another coach already wrote this client's list for that day.");
        }
        DietPlanBucket bucket = existing.bucketOn(LocalDate.now());
        if (bucket == DietPlanBucket.COMPLETED) {
            throw new ConflictException("Your client has already done that shop.");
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

    private String defaultTitle(String title, LocalDate listDate) {
        return (title == null || title.isBlank()) ? "Grocery list — " + listDate : title.trim();
    }

    /** The grocery half of the daily cap — see CoachDietPlanServiceImpl. */
    private void requireDailyAllowance(Long coachProfileId, Long clientProfileId) {
        LocalDateTime midnight = LocalDate.now().atStartOfDay();
        if (listRepository.countCreatedByCoachForClientSince(
                coachProfileId, clientProfileId, midnight) > 0) {
            throw new ConflictException(
                    "You've already written a grocery list for this client today."
                    + " You can write the next one after midnight.");
        }
    }
}
