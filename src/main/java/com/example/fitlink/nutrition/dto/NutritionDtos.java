package com.example.fitlink.nutrition.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** See ARCHITECTURE.md for why DTOs are separate from entities and why
 *  they're nested records inside one class per domain. */
public final class NutritionDtos {

    private NutritionDtos() {
    }

    /** One food line. Shared by coach-written plans and client logs — the same
     *  shape either way, so a client can seed their log from the coach's plan
     *  and adjust what they actually ate. */
    public record FoodItem(
            String mealType,        // BREAKFAST | LUNCH | DINNER | SNACK
            String name,
            String brand,           // nullable
            BigDecimal portionAmount,
            String portionUnit,     // GRAM | ML | PIECE | SERVING | CUP | TBSP | TSP | OZ
            Integer calories,
            BigDecimal proteinGrams,
            BigDecimal carbsGrams,
            BigDecimal fatGrams,
            String notes,
            Integer orderIndex
    ) {
    }

    /** Client writes (or replaces) their own food log for one day. The date is
     *  in the path, not here — the client picks the day first, then fills it. */
    public record SaveOwnDietPlanRequest(
            String title,
            String notes,
            List<FoodItem> foodItems
    ) {
    }

    /** Coach writes (or replaces) the plan for one client-day. */
    public record SaveCoachDietPlanRequest(
            Long clientProfileId,
            LocalDate planDate,
            String title,
            String notes,
            List<FoodItem> foodItems
    ) {
    }

    public record DietPlanResponse(
            Long id,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            LocalDate planDate,
            String source,          // COACH | CLIENT
            String bucket,          // UPCOMING | COMPLETED | UNUSED
            String title,
            String notes,
            LocalDateTime completedAt,
            List<FoodItem> foodItems,
            /** Whether the client may still change this day — false once the
             *  plan is COMPLETED or UNUSED. Sent so the UI doesn't have to
             *  re-derive the rule the server enforces. */
            Boolean editable,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
    }

    /**
     * Client asks their coach for a plan on one day.
     *
     * <p>{@code clientPackageId} is optional and names the purchase to draw on.
     * The diet screen leaves it null and lets the server pick the client's
     * longest-lived eligible package; the packages screen sends the id of the
     * card that was tapped, because a client holding diet packages with two
     * coaches means the coach whose card they are looking at. Either way the
     * server re-checks the package is theirs, includes a diet plan, and is
     * still alive — a bad id is refused, never silently substituted.
     */
    public record CreateDietPlanRequestRequest(
            LocalDate planDate,
            String note,
            Long clientPackageId
    ) {
    }

    public record DeclineDietPlanRequestRequest(String reason) {
    }

    public record DietPlanRequestResponse(
            Long id,
            Long clientProfileId,
            String clientName,
            Long coachProfileId,
            String coachName,
            Long clientPackageId,
            String packageName,
            LocalDate planDate,
            String status,          // PENDING | FULFILLED | DECLINED
            String note,
            String declineReason,
            LocalDateTime createdAt,
            LocalDateTime respondedAt
    ) {
    }

    /**
     * Everything the client's diet screen needs for a single day, so picking a
     * date is one call rather than three: what's on that day already, whether a
     * request is outstanding, and whether asking is even possible.
     */
    public record DietDayResponse(
            LocalDate planDate,
            DietPlanResponse plan,                  // null when the day is empty
            DietPlanRequestResponse pendingRequest, // null when nothing outstanding
            /** A package that includes diet plans, still alive, paid for. Null
             *  when the client has none — the day is then log-your-own only. */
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

    /** Copy an UNUSED day's food onto a free future day — the "the plan can
     *  still be used" half of what makes UNUSED non-destructive. */
    public record ReuseDietPlanRequest(LocalDate targetDate) {
    }

    /** Coach saves a reusable day of food, not tied to any client or date. */
    public record CreateDietTemplateRequest(
            String name,
            String notes,
            List<FoodItem> foodItems
    ) {
    }

    public record DietTemplateResponse(
            Long id,
            String name,
            String notes,
            List<FoodItem> foodItems,
            LocalDateTime createdAt
    ) {
    }
}
