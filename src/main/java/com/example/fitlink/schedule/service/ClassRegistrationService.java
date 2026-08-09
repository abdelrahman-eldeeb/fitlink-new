package com.example.fitlink.schedule.service;

public interface ClassRegistrationService {

    /** US-08 — registering decrements ClassSchedule.availableSlots. promoCode is optional (US-17). */
    void register(Long classScheduleId, Long clientProfileId, String promoCode, String paymentMethod);

    /** Cancelling restores the slot. */
    void cancel(Long classScheduleId, Long clientProfileId);

    /** US-13b — server-verified attendance, gates gym rating eligibility. */
    void markAttended(Long classScheduleId, Long clientProfileId);

    /** Gym-side "mark as completed" — bulk-attends every still-REGISTERED
     *  registrant for the class in one action, mirroring a coach completing
     *  a single booking. */
    void markAllAttendedForClass(Long classScheduleId, Long gymId);
}
