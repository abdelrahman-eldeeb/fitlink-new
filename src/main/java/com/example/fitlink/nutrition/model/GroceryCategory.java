package com.example.fitlink.nutrition.model;

/**
 * Roughly the aisle an item is found in. Grouping the list this way is what
 * makes it shoppable in one lap rather than four, so every item carries one —
 * {@link #OTHER} is the escape hatch, not a null.
 *
 * <p>A closed set for the same reason {@link PortionUnit} is one: the client
 * reads "خضار" and the coach reads "Produce", and only an enum lets both be
 * true of the same row.
 */
public enum GroceryCategory {
    PRODUCE,
    DAIRY,
    PROTEIN,
    BAKERY,
    GRAINS,
    PANTRY,
    FROZEN,
    BEVERAGES,
    SUPPLEMENTS,
    OTHER
}
