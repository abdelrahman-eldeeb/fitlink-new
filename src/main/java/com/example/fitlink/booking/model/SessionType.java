package com.example.fitlink.booking.model;

import com.example.fitlink.workinghours.model.DeliveryMode;

public enum SessionType {
    IN_PERSON,           // kept for backward compat with existing bookings
    ONLINE,
    INDIVIDUAL,          // 1-on-1 in-person (replaces IN_PERSON for new bookings)
    ASSESSMENT_IN_PERSON,
    ASSESSMENT_ONLINE;

    public boolean isOnline() {
        return this == ONLINE || this == ASSESSMENT_ONLINE;
    }

    private boolean isAssessment() {
        return this == ASSESSMENT_IN_PERSON || this == ASSESSMENT_ONLINE;
    }

    /**
     * The same kind of session, delivered the other way round.
     *
     * A slot's delivery mode and the booking's type have to agree — booking
     * refuses the pair otherwise — so anything that moves a booking to a slot in
     * the other mode has to carry the type across with it. An assessment stays
     * an assessment; a regular session lands on INDIVIDUAL rather than the
     * legacy IN_PERSON, which is what new bookings use.
     */
    public SessionType inMode(DeliveryMode mode) {
        boolean wantOnline = mode == DeliveryMode.ONLINE;
        if (isOnline() == wantOnline) return this;
        if (isAssessment()) return wantOnline ? ASSESSMENT_ONLINE : ASSESSMENT_IN_PERSON;
        return wantOnline ? ONLINE : INDIVIDUAL;
    }
}
