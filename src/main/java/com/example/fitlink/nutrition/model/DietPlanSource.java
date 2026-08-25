package com.example.fitlink.nutrition.model;

/** Who wrote the day's plan — or its grocery list, which is the same question
 *  about the same two people. A day holds exactly one of each, so this is also
 *  the answer to "is this my coach's or my own" on the client's screen. */
public enum DietPlanSource {
    /** Written by a nutrition-certified coach against a package that includes
     *  diet plans, normally in answer to a DietPlanRequest or a
     *  GroceryListRequest. */
    COACH,
    /** The client's own food log or shopping list — open to every client,
     *  package or not. */
    CLIENT
}
