package com.example.fitlink.nutrition.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * One food inside a {@link DietTemplate}. Field-for-field the same shape as
 * {@link DietFoodItem} — see phase_ab_diet_templates.sql for why they are two
 * tables rather than one with a nullable owner.
 */
@Entity
@Table(name = "diet_template_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DietTemplateItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "diet_template_id", nullable = false)
    private DietTemplate template;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false, length = 12)
    private MealType mealType;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 120)
    private String brand;

    @Column(name = "portion_amount", precision = 8, scale = 2)
    private BigDecimal portionAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "portion_unit", length = 10)
    private PortionUnit portionUnit;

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
