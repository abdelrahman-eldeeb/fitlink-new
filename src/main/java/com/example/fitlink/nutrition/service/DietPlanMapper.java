package com.example.fitlink.nutrition.service;

import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanRequestResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietPlanResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.DietTemplateResponse;
import com.example.fitlink.nutrition.dto.NutritionDtos.FoodItem;
import com.example.fitlink.nutrition.model.DietFoodItem;
import com.example.fitlink.nutrition.model.DietPlan;
import com.example.fitlink.nutrition.model.DietPlanBucket;
import com.example.fitlink.nutrition.model.DietPlanRequest;
import com.example.fitlink.nutrition.model.DietPlanSource;
import com.example.fitlink.nutrition.model.DietTemplate;
import com.example.fitlink.nutrition.model.DietTemplateItem;
import com.example.fitlink.nutrition.model.MealType;
import com.example.fitlink.nutrition.model.PortionUnit;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/** Entity ↔ DTO translation for the diet-plan screens, plus the parsing of the
 *  two client-supplied enums, which is the only place a bad value can arrive. */
@Component
public class DietPlanMapper {

    public DietPlanResponse toResponse(DietPlan plan) {
        return toResponse(plan, LocalDate.now());
    }

    public DietPlanResponse toResponse(DietPlan plan, LocalDate today) {
        DietPlanBucket bucket = plan.bucketOn(today);
        return new DietPlanResponse(
                plan.getId(),
                plan.getClient().getId(),
                plan.getClient().getUser().getFullName(),
                plan.getCoach() != null ? plan.getCoach().getId() : null,
                plan.getCoach() != null ? plan.getCoach().getUser().getFullName() : null,
                plan.getPlanDate(),
                plan.getSource().name(),
                bucket.name(),
                plan.getTitle(),
                plan.getNotes(),
                plan.getCompletedAt(),
                plan.getFoodItems().stream().map(this::toItem).toList(),
                clientCanEdit(plan, bucket),
                plan.getCreatedAt(),
                plan.getUpdatedAt());
    }

    /**
     * Whether the client may still change this day's content.
     *
     * <p>Two separate reasons it can be false. A coach's plan is never the
     * client's to rewrite — they follow it or they don't. And an UNUSED day is
     * frozen for everyone, because it is a record of a day that has already
     * gone by.
     */
    private boolean clientCanEdit(DietPlan plan, DietPlanBucket bucket) {
        return plan.getSource() == DietPlanSource.CLIENT && bucket != DietPlanBucket.UNUSED;
    }

    public FoodItem toItem(DietFoodItem i) {
        return new FoodItem(
                i.getMealType().name(),
                i.getName(),
                i.getBrand(),
                i.getPortionAmount(),
                i.getPortionUnit() != null ? i.getPortionUnit().name() : null,
                i.getCalories(),
                i.getProteinGrams(),
                i.getCarbsGrams(),
                i.getFatGrams(),
                i.getNotes(),
                i.getOrderIndex());
    }

    /**
     * Rebuilds a plan's food list from a submitted one, replacing whatever was
     * there. Same "replace on resubmit" the workout plan and log both use — the
     * client edits the whole day in one form, so diffing individual rows would
     * be work with no user-visible difference.
     */
    public void replaceItems(DietPlan plan, List<FoodItem> submitted) {
        plan.getFoodItems().clear();
        for (FoodItem item : clean(submitted, "day")) {
            plan.getFoodItems().add(DietFoodItem.builder()
                    .dietPlan(plan)
                    .mealType(parseMeal(item.mealType()))
                    .name(item.name())
                    .brand(item.brand())
                    .portionAmount(item.portionAmount())
                    .portionUnit(parseUnit(item.portionUnit()))
                    .calories(item.calories())
                    .proteinGrams(item.proteinGrams())
                    .carbsGrams(item.carbsGrams())
                    .fatGrams(item.fatGrams())
                    .notes(item.notes())
                    .orderIndex(item.orderIndex())
                    .build());
        }
    }

    /** The template counterpart. Same rows, different owner — see
     *  phase_ab_diet_templates.sql for why they are two tables. */
    public void replaceItems(DietTemplate template, List<FoodItem> submitted) {
        template.getItems().clear();
        for (FoodItem item : clean(submitted, "template")) {
            template.getItems().add(DietTemplateItem.builder()
                    .template(template)
                    .mealType(parseMeal(item.mealType()))
                    .name(item.name())
                    .brand(item.brand())
                    .portionAmount(item.portionAmount())
                    .portionUnit(parseUnit(item.portionUnit()))
                    .calories(item.calories())
                    .proteinGrams(item.proteinGrams())
                    .carbsGrams(item.carbsGrams())
                    .fatGrams(item.fatGrams())
                    .notes(item.notes())
                    .orderIndex(item.orderIndex())
                    .build());
        }
    }

    /**
     * Drops blank rows, trims the free text and resequences orderIndex, so the
     * stored order is the submitted order however the client numbered it.
     *
     * @param owner what an empty list is empty of, for the error message
     */
    private List<FoodItem> clean(List<FoodItem> submitted, String owner) {
        List<FoodItem> kept = submitted == null ? List.of() : submitted.stream()
                .filter(i -> i.name() != null && !i.name().isBlank())
                .toList();
        if (kept.isEmpty()) {
            throw new BadRequestException("Add at least one food to this " + owner + ".");
        }
        return java.util.stream.IntStream.range(0, kept.size())
                .mapToObj(i -> {
                    FoodItem raw = kept.get(i);
                    return new FoodItem(raw.mealType(), raw.name().trim(), blankToNull(raw.brand()),
                            raw.portionAmount(), raw.portionUnit(), raw.calories(),
                            raw.proteinGrams(), raw.carbsGrams(), raw.fatGrams(),
                            blankToNull(raw.notes()), i);
                })
                .toList();
    }

    public FoodItem toItem(DietTemplateItem i) {
        return new FoodItem(
                i.getMealType().name(),
                i.getName(),
                i.getBrand(),
                i.getPortionAmount(),
                i.getPortionUnit() != null ? i.getPortionUnit().name() : null,
                i.getCalories(),
                i.getProteinGrams(),
                i.getCarbsGrams(),
                i.getFatGrams(),
                i.getNotes(),
                i.getOrderIndex());
    }

    public DietTemplateResponse toResponse(DietTemplate t) {
        return new DietTemplateResponse(
                t.getId(),
                t.getName(),
                t.getNotes(),
                t.getItems().stream().map(this::toItem).toList(),
                t.getCreatedAt());
    }

    public DietPlanRequestResponse toResponse(DietPlanRequest r) {
        return new DietPlanRequestResponse(
                r.getId(),
                r.getClient().getId(),
                r.getClient().getUser().getFullName(),
                r.getCoach().getId(),
                r.getCoach().getUser().getFullName(),
                r.getClientPackage().getId(),
                r.getClientPackage().getCoachPackage().getName(),
                r.getPlanDate(),
                r.getStatus().name(),
                r.getNote(),
                r.getDeclineReason(),
                r.getCreatedAt(),
                r.getRespondedAt());
    }

    /** Defaults rather than rejects: an unlabelled food is a snack, which is
     *  closer to right than refusing the whole day's log over one dropdown. */
    private MealType parseMeal(String raw) {
        if (raw == null || raw.isBlank()) return MealType.SNACK;
        try {
            return MealType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown meal: " + raw);
        }
    }

    private PortionUnit parseUnit(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return PortionUnit.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown portion unit: " + raw);
        }
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
