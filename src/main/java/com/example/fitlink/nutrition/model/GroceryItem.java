package com.example.fitlink.nutrition.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * One thing to buy, in the quantity and brand it was prescribed or wanted in.
 *
 * <p>Flat list under the list rather than a categories-then-items hierarchy,
 * with the aisle carried on the row — the same call {@link DietFoodItem} makes
 * with {@code mealType}, and for the same reason: the whole list is edited as
 * one form, and an intermediate Category entity would exist only to be
 * flattened again on read.
 */
@Entity
@Table(name = "grocery_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroceryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grocery_list_id", nullable = false)
    private GroceryList groceryList;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private GroceryCategory category;

    @Column(nullable = false, length = 150)
    private String name;

    /** Optional, and the same judgement {@link DietFoodItem#getBrand()} makes:
     *  loose tomatoes have no brand, "Juhayna skim milk" is not "milk". */
    @Column(length = 120)
    private String brand;

    @Column(precision = 8, scale = 2)
    private BigDecimal quantity;

    /** Reuses the portion units the diet plan already speaks, so a coach can
     *  carry a food straight from a plan onto a list without re-picking it. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private PortionUnit unit;

    @Column(length = 500)
    private String notes;

    /**
     * Ticked off in the shop. The one field on a coach-written list the client
     * may change — the coach says what to buy, only the shopper knows what
     * ended up in the trolley.
     */
    @Column(nullable = false)
    @Builder.Default
    private boolean purchased = false;

    @Column(name = "order_index", nullable = false)
    @Builder.Default
    private Integer orderIndex = 0;
}
