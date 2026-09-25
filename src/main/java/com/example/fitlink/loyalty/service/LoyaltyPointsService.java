package com.example.fitlink.loyalty.service;

/**
 * Points are earned by <em>showing up</em>, not by paying.
 *
 * <p>Every award below is triggered by a QR scan and nothing else. Buying a
 * package used to pay out at checkout, a session at completion, a cash class the
 * moment the gym ticked "confirmed" — all of which paid a client for a
 * transaction rather than for turning up, and none of which had anyone present
 * to witness it. Moving them behind the scan means points and the money they
 * shadow now settle at the same instant, on the same evidence.
 */
public interface LoyaltyPointsService {

    // Each returns the points actually awarded: 0 for a suspended client, who
    // earns nothing (owner rule 2026-09-18). Values: fitlink.loyalty.points.*.

    /** US-48 — a session, awarded when its QR is scanned. Covers a package- or
     *  membership-funded session too: attending is attending, however it was
     *  paid for. */
    int awardForCompletedBooking(Long clientProfileId);

    /** US-48 — a gym class, awarded when its QR is scanned. */
    int awardForAttendedClass(Long clientProfileId);

    /** A package purchase, awarded on the scan that settles it. */
    int awardForPackagePurchase(Long clientProfileId);

    /** A membership purchase, awarded on the first entry scan — the point at
     *  which the membership has actually been used for something. */
    int awardForMembershipPurchase(Long clientProfileId);

    /** One walk through the door on a membership, awarded per scanned entry.
     *  The only award that can fire repeatedly for one purchase, because it is
     *  the only one paying for a repeated act. */
    int awardForGymEntry(Long clientProfileId);
}
