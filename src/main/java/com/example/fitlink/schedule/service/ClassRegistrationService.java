package com.example.fitlink.schedule.service;

public interface ClassRegistrationService {

    /** US-08 — registering decrements ClassSchedule.availableSlots. */
    void register(Long classScheduleId, Long clientProfileId);

    /** Cancelling restores the slot. */
    void cancel(Long classScheduleId, Long clientProfileId);
}
