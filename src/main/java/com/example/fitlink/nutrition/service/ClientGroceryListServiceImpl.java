package com.example.fitlink.nutrition.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.nutrition.dto.GroceryDtos.CreateGroceryListRequestRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryDayResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListRequestResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.GroceryListResponse;
import com.example.fitlink.nutrition.dto.GroceryDtos.ReuseGroceryListRequest;
import com.example.fitlink.nutrition.dto.GroceryDtos.SaveOwnGroceryListRequest;
import com.example.fitlink.nutrition.model.DietPlanBucket;
import com.example.fitlink.nutrition.model.DietPlanRequestStatus;
import com.example.fitlink.nutrition.model.DietPlanSource;
import com.example.fitlink.nutrition.model.GroceryItem;
import com.example.fitlink.nutrition.model.GroceryList;
import com.example.fitlink.nutrition.model.GroceryListRequest;
import com.example.fitlink.nutrition.repository.GroceryListRepository;
import com.example.fitlink.nutrition.repository.GroceryListRequestRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The client's half of grocery lists: their own shopping lists, and asking a
 * coach for one on a day a diet-plan package covers.
 *
 * <p>Deliberately the diet plan's rules again — one list per day whoever wrote
 * it, a coach's list is not the client's to rewrite, a day that went by unshopped
 * is frozen — because it is the same arrangement between the same two people.
 * The two places it departs are called out where they happen: ticking items off
 * works on a coach's list, and the shopping may be marked done ahead of the day.
 */
@Service
@RequiredArgsConstructor
public class ClientGroceryListServiceImpl implements ClientGroceryListService {

    private final GroceryListRepository listRepository;
    private final GroceryListRequestRepository requestRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final DietPackageEligibility eligibility;
    private final GroceryListMapper mapper;
    private final NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public List<GroceryListResponse> listLists(Long clientProfileId) {
        LocalDate today = LocalDate.now();
        return listRepository.findByClientId(clientProfileId).stream()
                .map(l -> mapper.toResponse(l, today))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public GroceryDayResponse getDay(Long clientProfileId, LocalDate listDate) {
        GroceryListResponse list = listRepository.findByClientIdAndListDate(clientProfileId, listDate)
                .map(mapper::toResponse)
                .orElse(null);

        GroceryListRequestResponse pending = requestRepository
                .findLiveByClientIdAndListDate(clientProfileId, listDate)
                .filter(r -> r.getStatus() == DietPlanRequestStatus.PENDING)
                .map(mapper::toResponse)
                .orElse(null);

        DietPackageEligibility.Result result = eligibility.evaluate(
                clientProfileId, listDate, null, DietPackageEligibility.Ask.GROCERY_LIST);

        // A day that is already spoken for isn't blocked by the package rules —
        // it's blocked by itself, and saying so is more use than repeating that
        // the package is fine.
        String blockedReason = result.eligible() ? null : result.reason();
        if (list != null) {
            blockedReason = "You already have a grocery list for this day.";
        } else if (pending != null) {
            blockedReason = "You've already asked your coach for a list for this day.";
        }

        ClientPackage pkg = result.pkg();
        return new GroceryDayResponse(
                listDate,
                list,
                pending,
                pkg != null ? pkg.getId() : null,
                pkg != null ? pkg.getCoach().getUser().getFullName() : null,
                pkg != null ? pkg.getCoach().getId() : null,
                blockedReason);
    }

    @Override
    @Transactional
    public GroceryListResponse saveOwnList(Long clientProfileId, LocalDate listDate,
                                           SaveOwnGroceryListRequest request) {
        ClientProfile client = findClient(clientProfileId);
        Optional<GroceryList> existing = listRepository.findByClientIdAndListDate(clientProfileId, listDate);

        GroceryList list;
        if (existing.isPresent()) {
            list = existing.get();
            if (list.getSource() == DietPlanSource.COACH) {
                throw new ConflictException("Your coach wrote the list for this day. You can tick"
                        + " items off as you buy them — write your own list on a day they haven't"
                        + " written for.");
            }
            if (list.bucket() == DietPlanBucket.UNUSED) {
                throw new ConflictException("This day has passed without being marked shopped, so"
                        + " it can't be changed. You can still copy it onto another day.");
            }
        } else {
            // A day the coach is already working on isn't free to fill in — the
            // list they send back would have nowhere to land.
            requestRepository.findLiveByClientIdAndListDate(clientProfileId, listDate)
                    .filter(r -> r.getStatus() == DietPlanRequestStatus.PENDING)
                    .ifPresent(r -> {
                        throw new ConflictException("You've asked your coach for a list for this day."
                                + " Cancel that request first if you'd rather write your own.");
                    });
            list = GroceryList.builder()
                    .client(client)
                    .listDate(listDate)
                    .source(DietPlanSource.CLIENT)
                    .build();
        }

        list.setTitle(defaultTitle(request.title(), listDate));
        list.setNotes(request.notes());
        mapper.replaceItems(list, request.items());
        list.setUpdatedAt(LocalDateTime.now());

        // Writing up a day that has already gone is recording a shop that
        // happened, not planning one — so it lands complete rather than
        // arriving pre-expired in the unused pile the moment it is saved.
        if (list.getCompletedAt() == null && listDate.isBefore(LocalDate.now())) {
            list.setCompletedAt(LocalDateTime.now());
        }

        return mapper.toResponse(listRepository.save(list));
    }

    @Override
    @Transactional
    public GroceryListResponse setItemPurchased(Long clientProfileId, Long listId, Long itemId,
                                                boolean purchased) {
        GroceryList list = findOwnedList(clientProfileId, listId);
        // Note what is NOT checked here: who wrote the list. Ticking an item is
        // the client reporting what they bought, which is theirs to say even
        // when the coach chose what to buy. An unused day is closed to both —
        // it's a record of a shop that never happened.
        if (list.bucket() == DietPlanBucket.UNUSED) {
            throw new ConflictException("This day has passed, so its list can no longer be changed.");
        }

        GroceryItem item = list.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + itemId));
        item.setPurchased(purchased);
        list.setUpdatedAt(LocalDateTime.now());

        return mapper.toResponse(listRepository.save(list));
    }

    @Override
    @Transactional
    public GroceryListResponse markCompleted(Long clientProfileId, Long listId) {
        GroceryList list = findOwnedList(clientProfileId, listId);
        DietPlanBucket bucket = list.bucket();

        if (bucket == DietPlanBucket.COMPLETED) {
            throw new ConflictException("This list is already marked shopped.");
        }
        if (bucket == DietPlanBucket.UNUSED) {
            throw new ConflictException("This day has passed. Lists that weren't marked shopped on"
                    + " the day stay unused — you can still copy this one onto another day.");
        }
        // The diet plan refuses to be completed in advance, because "I followed
        // it" can't be said before the day. Shopping is the opposite: buying
        // Friday's food on Wednesday is exactly how a shopping list gets used,
        // so a future list may be marked shopped.

        list.setCompletedAt(LocalDateTime.now());
        list.setUpdatedAt(LocalDateTime.now());
        return mapper.toResponse(listRepository.save(list));
    }

    @Override
    @Transactional
    public void deleteOwnList(Long clientProfileId, Long listId) {
        GroceryList list = findOwnedList(clientProfileId, listId);
        if (list.getSource() == DietPlanSource.COACH) {
            throw new ConflictException("Your coach wrote this list, so it isn't yours to remove.");
        }
        if (list.bucket() == DietPlanBucket.UNUSED) {
            throw new ConflictException("A day that has already passed stays on your record.");
        }
        listRepository.delete(list);
    }

    @Override
    @Transactional
    public GroceryListResponse reuse(Long clientProfileId, Long listId,
                                     ReuseGroceryListRequest request) {
        GroceryList source = findOwnedList(clientProfileId, listId);
        LocalDate target = request.targetDate();
        if (target == null) throw new ConflictException("Pick a day to copy this list onto.");
        if (target.isBefore(LocalDate.now())) {
            throw new ConflictException("Pick today or a day still to come.");
        }
        if (listRepository.findByClientIdAndListDate(clientProfileId, target).isPresent()) {
            throw new ConflictException("You already have a grocery list for that day.");
        }
        requestRepository.findLiveByClientIdAndListDate(clientProfileId, target)
                .filter(r -> r.getStatus() == DietPlanRequestStatus.PENDING)
                .ifPresent(r -> {
                    throw new ConflictException("You've asked your coach for a list for that day.");
                });

        // The copy is the client's own, even when the original came from a
        // coach: nobody prescribed it for the new day, the client chose to shop
        // it again. That also keeps it editable, which a coach list wouldn't be.
        GroceryList copy = GroceryList.builder()
                .client(source.getClient())
                .listDate(target)
                .source(DietPlanSource.CLIENT)
                .title(source.getTitle())
                .notes(source.getNotes())
                .build();
        mapper.replaceItems(copy, mapper.toFreshItems(source));
        copy.setUpdatedAt(LocalDateTime.now());

        return mapper.toResponse(listRepository.save(copy));
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroceryListRequestResponse> listRequests(Long clientProfileId) {
        return requestRepository.findByClientId(clientProfileId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public GroceryListRequestResponse requestCoachList(Long clientProfileId,
                                                       CreateGroceryListRequestRequest request) {
        LocalDate listDate = request.listDate();
        if (listDate == null) throw new ConflictException("Pick the day you want a list for.");

        ClientPackage pkg = eligibility.require(clientProfileId, listDate, null,
                request.clientPackageId(), DietPackageEligibility.Ask.GROCERY_LIST);

        if (listRepository.findByClientIdAndListDate(clientProfileId, listDate).isPresent()) {
            throw new ConflictException("You already have a grocery list for this day.");
        }
        requestRepository.findLiveByClientIdAndListDate(clientProfileId, listDate)
                .ifPresent(r -> {
                    throw new ConflictException("You've already asked for a list for this day.");
                });

        ClientProfile client = findClient(clientProfileId);
        GroceryListRequest saved = requestRepository.save(GroceryListRequest.builder()
                .client(client)
                .coach(pkg.getCoach())
                .clientPackage(pkg)
                .listDate(listDate)
                .status(DietPlanRequestStatus.PENDING)
                .note(request.note())
                .build());

        // Without this the request sits in a screen the coach has no reason to
        // open — nothing else on their side changes when one arrives.
        notificationService.notify(pkg.getCoach().getUser().getId(),
                "Grocery list requested",
                client.getUser().getFullName() + " asked you for a grocery list for " + listDate + ".",
                "grocery.requested",
                Map.of("client", String.valueOf(client.getUser().getFullName()),
                        "date", String.valueOf(listDate)));

        return mapper.toResponse(saved);
    }

    @Override
    @Transactional
    public void cancelRequest(Long clientProfileId, Long requestId) {
        GroceryListRequest req = requestRepository.findById(requestId)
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

    private GroceryList findOwnedList(Long clientProfileId, Long listId) {
        GroceryList list = listRepository.findById(listId)
                .orElseThrow(() -> new ResourceNotFoundException("Grocery list not found: " + listId));
        if (!list.getClient().getId().equals(clientProfileId)) {
            throw new ConflictException("This grocery list doesn't belong to you.");
        }
        return list;
    }

    /** A day is identifiable by its date alone, so an untitled list gets one
     *  rather than forcing the client to name their weekly shop. */
    private String defaultTitle(String title, LocalDate listDate) {
        return (title == null || title.isBlank()) ? "Grocery list — " + listDate : title.trim();
    }
}
