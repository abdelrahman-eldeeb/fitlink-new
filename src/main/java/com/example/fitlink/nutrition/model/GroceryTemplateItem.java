package com.example.fitlink.nutrition.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * One thing to buy inside a {@link GroceryTemplate}. {@link GroceryItem} minus
 * {@code purchased}, which a template has no business carrying — nothing has
 * been shopped for yet. See phase_ab_diet_templates.sql for why templates get
 * their own item table rather than a nullable owner on the real one.
 */
@Entity
@Table(name = "grocery_template_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroceryTemplateItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grocery_template_id", nullable = false)
    private GroceryTemplate template;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private GroceryCategory category;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 120)
    private String brand;

    @Column(precision = 8, scale = 2)
    private BigDecimal quantity;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private PortionUnit unit;

    @Column(length = 500)
    private String notes;

    @Column(name = "order_index", nullable = false)
    @Builder.Default
    private Integer orderIndex = 0;
}
