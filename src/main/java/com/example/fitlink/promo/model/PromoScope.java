package com.example.fitlink.promo.model;

public enum PromoScope {
    PLATFORM,
    COACH,
    GYM,
    /** US-47b — personal to one client (e.g. a referral welcome code); only
     *  that client can redeem it, and never through the admin creation flow. */
    CLIENT
}
