package com.example.fitlink.health.model;

/** Standard fitness-industry activity tiers - a small, well-known bounded
 *  set, unlike fitnessGoal (free text) which is too open-ended to enum. */
public enum ActivityLevel {
    SEDENTARY,
    LIGHTLY_ACTIVE,
    MODERATELY_ACTIVE,
    VERY_ACTIVE,
    EXTRA_ACTIVE
}
