package com.example.fitlink.nutrition.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The grocery-list half of nutrition. Its own class rather than more records
 * inside {@link NutritionDtos}: the two sets never appear in the same response,
 * and one file holding both would be read as one screen's contract when it is
 * two.
 *
 * <p>See ARCHITECTURE.md for why DTOs are separate from entities at all.
 */
public final class GroceryDtos {

    private GroceryDtos() {
    }

    /**
     * One thing to buy. Named for the wire rather than after the entity it
     * mirrors, because {@code GroceryItem} on both sides of the mapper reads as
     * a bug the first three times you meet it.
     *
     * <p>Shared by coach-written lists and clients' own — the
     * same shape either way, so a client can seed their list from the coach's
     * and change what they actually plan to buy.
     */
    public record ShoppingItem(
            /** Row identity, so ticking one item can name it. Null on the way
             *  in: a submitted list replaces whatever was there, and the ids
             *  the client last saw are the ids of rows about to be dropped. */
            Long id,
            String category,        // PRODUCE | DAIRY | PROTEIN | BAKERY | GRAINS
                                    // | PANTRY | FROZEN | BEVERAGES | SUPPLEMENTS | OTHER
            String name,
            String brand,           // nullable
            BigDecimal quantity,
            String unit,            // GRAM | ML | PIECE | SERVING | CUP | TBSP | TSP | OZ
            String notes,
            Boolean purchased,
            Integer orderIndex
    ) {
    }

    /** Client writes (or replaces) their own list for one day. The date is in
     *  the path, not here — the client picks the day first, then fills it. */
    public record SaveOwnGroceryListRequest(
            String title,
            String notes,
            List<ShoppingItem> items
    ) {
    }

    /** Coach writes (or rewrites) the list for one client-day. */
    public record SaveCoachGroceryListRequest(
            Long clientProfileId,
            LocalDate listDate,
            String title,
            String notes,
            List<ShoppingItem> items
    ) {
    }

    /** Tick one item off, or untick it. The only write a client may make
     *  against a list their coach wrote. */
    public record SetItemPurchasedRequest(Boolean purchased) {
    }

    public record GroceryListResponse(
            Long id,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            LocalDate listDate,
            String source,          // COACH | CLIENT
            String bucket,          // UPCOMING | COMPLETED | UNUSED
            String title,
            String notes,
            LocalDateTime completedAt,
            List<ShoppingItem> items,
            /** How far through the shopping the client is, so the screen can
             *  show "4 of 11" without counting a list it may have filtered. */
            Integer purchasedCount,
            Integer itemCount,
            /** Whether the client may still rewrite this list — false once it
             *  is the coach's, or once the day has gone unused. Ticking items
             *  is governed separately by {@link #tickable()}. */
            Boolean editable,
            /** Whether items may still be ticked off. True on a coach's list
             *  too, which is the point: the coach says what to buy, the client
             *  says what they bought. */
            Boolean tickable,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
    }

    /** Client asks their coach for a list on one day. {@code clientPackageId} is
     *  optional and names the purchase to draw on — see
     *  {@link NutritionDtos.CreateDietPlanRequestRequest} for why. */
    public record CreateGroceryListRequestRequest(
            LocalDate listDate,
            String note,
            Long clientPackageId
    ) {
    }

    public record DeclineGroceryListRequestRequest(String reason) {
    }

    public record GroceryListRequestResponse(
            Long id,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            Long clientPackageId,
            String packageName,
            LocalDate listDate,
            String status,          // PENDING | FULFILLED | DECLINED
            String note,
            String declineReason,
            LocalDateTime createdAt,
            LocalDateTime respondedAt
    ) {
    }

    /**
     * Everything the client's grocery screen needs for a single day, so picking
     * a date is one call rather than three: what's on that day already, whether
     * a request is outstanding, and whether asking is even possible.
     */
    public record GroceryDayResponse(
            LocalDate listDate,
            GroceryListResponse list,                  // null when the day is empty
            GroceryListRequestResponse pendingRequest, // null when nothing outstanding
            /** A package that includes diet plans, still alive, paid for. Null
             *  when the client has none — the day is then write-your-own only. */
            Long eligibleClientPackageId,
            String eligibleCoachName,
            Long eligibleCoachProfileId,
            /** Why asking isn't offered, when it isn't. Null when it is. */
            String requestBlockedReason,
            /** The same, as a code the client translates — a
             *  DietPackageEligibility.Blocked name. The reason above is its
             *  English fallback. */
            String requestBlockedCode
    ) {
    }

    /** Copy a list onto a free day — what keeps an unused day from meaning the
     *  list is lost, and what makes a weekly shop two taps instead of retyping. */
    public record ReuseGroceryListRequest(LocalDate targetDate) {
    }

    /** Coach saves a reusable shopping list, not tied to any client or date. */
    public record CreateGroceryTemplateRequest(
            String name,
            String notes,
            List<ShoppingItem> items
    ) {
    }

    public record GroceryTemplateResponse(
            Long id,
            String name,
            String notes,
            List<ShoppingItem> items,
            LocalDateTime createdAt
    ) {
    }
}
