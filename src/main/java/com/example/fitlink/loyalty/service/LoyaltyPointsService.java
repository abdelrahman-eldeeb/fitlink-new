package com.example.fitlink.loyalty.service;

public interface LoyaltyPointsService {

    /** US-48 — called when a coach session's booking flips to COMPLETED. */
    void awardForCompletedBooking(Long clientProfileId);

    /** US-48 — called when a client is marked attended for a gym class. */
    void awardForAttendedClass(Long clientProfileId);
}
