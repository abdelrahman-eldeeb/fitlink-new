package com.example.fitlink.loyalty.model;

/** US-49b — who a perk is "in agreement with." PLATFORM perks are funded by
 *  FitLink itself; COACH/GYM perks are funded by that specific partner and
 *  only they see redemption analytics for it (US-50). */
public enum LoyaltyPerkScope {
    PLATFORM,
    COACH,
    GYM
}
