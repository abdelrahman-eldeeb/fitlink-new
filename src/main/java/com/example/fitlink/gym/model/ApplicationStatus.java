package com.example.fitlink.gym.model;

/** Status of a coach's application to a gym position (US-03b/US-03c).
 *  WITHDRAWN (phase_bj): still PENDING when the gym was suspended. Final. */
public enum ApplicationStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    WITHDRAWN
}
