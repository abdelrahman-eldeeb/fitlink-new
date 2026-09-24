package com.example.fitlink.schedule.service;

public interface ClassRegistrationService {

    /** US-08 — registering decrements ClassSchedule.availableSlots. promoCode is
     *  optional (US-17); clientMembershipId is set only when the client is using a
     *  class-covering membership, in which case it overrides paymentMethod. */
    void register(Long classScheduleId, Long clientProfileId, String promoCode,
                  String paymentMethod, Long clientMembershipId);

    /** Cancelling restores the slot. */
    void cancel(Long classScheduleId, Long clientProfileId);

    /**
     * The class's coach marks a place completed — ATTENDED -> COMPLETED, the
     * same rule as a session (owner, 2026-09-24): only after its QR was
     * scanned, at any time after that. Pressed twice, the second changes
     * nothing.
     */
    void completeAsCoach(Long classScheduleId, Long clientProfileId, Long coachUserId);

    /** The gym does the same, but only for a class that has no coach — there
     *  is nobody else to. A class with a coach is the coach's to complete. */
    void completeAsGym(Long classScheduleId, Long clientProfileId);

    /** The gym completes every attended place of a class with no coach at once. */
    void completeAllAttendedForClass(Long classScheduleId, Long gymId);

    /** phase_bq — the gym adds an attendee who booked with it directly: one
     *  place, no payment, no account. Returns the new place's id. */
    Long addExternalAttendee(Long gymId, Long classScheduleId, String clientName, String clientPhone);

    /** phase_bq — corrects an external attendee's name or phone; nothing else. */
    void updateExternalAttendee(Long gymId, Long classScheduleId, Long registrationId,
                                String clientName, String clientPhone);

    /** phase_bq — the gym cancels an external attendee, at any time; the
     *  place goes back to the class and nothing else happens. */
    void cancelExternalAttendee(Long gymId, Long classScheduleId, Long registrationId);
}
