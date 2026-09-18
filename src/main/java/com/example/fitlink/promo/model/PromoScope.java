package com.example.fitlink.promo.model;

public enum PromoScope {
    PLATFORM,
    COACH,
    GYM,
    /** US-47b — personal to one client (e.g. a referral welcome code); only
     *  that client can redeem it, and never through the admin creation flow. */
    CLIENT,
    /** phase_ay — only the clients the admin listed (promo_code_clients), on
     *  any purchase. Not CLIENT: that is one client's own referral code. */
    CLIENT_LIST
}
