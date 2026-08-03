package com.example.fitlink.loyalty.service;

public interface LoyaltyPointsService {

    /** US-48 — called when a coach session's booking flips to COMPLETED. */
    void awardForCompletedBooking(Long clientProfileId);

    /** US-48 — called when a client is marked attended for a gym class. */
    void awardForAttendedClass(Long clientProfileId);

    /** Awarded once the package is actually usable — on purchase for a card
     *  payment, or on the coach/gym confirming a cash one. */
    void awardForPackagePurchase(Long clientProfileId);

    /** Same, for a membership. */
    void awardForMembershipPurchase(Long clientProfileId);
}
