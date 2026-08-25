package com.example.fitlink.nutrition.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * One food on one day, in the portion and brand it was prescribed or eaten in.
 *
 * <p>Flat list under the plan rather than a meals-then-items hierarchy, with
 * the sitting carried on the row: the client edits this as a single list, and
 * an intermediate Meal entity would exist only to be flattened again on read.
 * Same call {@code Exercise} makes under a workout plan.
 */
@Entity
@Table(name = "diet_food_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DietFoodItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "diet_plan_id", nullable = false)
    private DietPlan dietPlan;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false, length = 12)
    private MealType mealType;

    @Column(nullable = false, length = 150)
    private String name;

    /** Optional — home-cooked food has no brand, but "Juhayna skim milk" and
     *  plain "milk" are different enough to be worth recording when there is. */
    @Column(length = 120)
    private String brand;

    @Column(name = "portion_amount", precision = 8, scale = 2)
    private BigDecimal portionAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "portion_unit", length = 10)
    private PortionUnit portionUnit;

    /** Optional throughout. A coach writing a plan usually fills these in; a
     *  client logging a home-cooked meal usually can't, and refusing the log
     *  over a missing macro would just stop them logging. */
    private Integer calories;

    @Column(name = "protein_grams", precision = 6, scale = 2)
    private BigDecimal proteinGrams;

    @Column(name = "carbs_grams", precision = 6, scale = 2)
    private BigDecimal carbsGrams;

    @Column(name = "fat_grams", precision = 6, scale = 2)
    private BigDecimal fatGrams;

    @Column(length = 500)
    private String notes;

    @Column(name = "order_index", nullable = false)
    @Builder.Default
    private Integer orderIndex = 0;
}
