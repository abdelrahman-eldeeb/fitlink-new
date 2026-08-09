package com.example.fitlink.common.hero;

/**
 * The sign-up slideshow's slots, in display order.
 *
 * Clients get two slides because they arrive looking for one of two different
 * things — a coach or a gym — and a single slide can only sell one of them.
 * Coaches and gyms get one each, since their pitch is singular.
 */
public enum HeroSlot {
    CLIENT_COACH,
    CLIENT_GYM,
    COACH,
    GYM
}
