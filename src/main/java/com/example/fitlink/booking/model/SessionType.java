package com.example.fitlink.booking.model;

public enum SessionType {
    IN_PERSON,           // kept for backward compat with existing bookings
    ONLINE,
    INDIVIDUAL,          // 1-on-1 in-person (replaces IN_PERSON for new bookings)
    ASSESSMENT_IN_PERSON,
    ASSESSMENT_ONLINE
}
