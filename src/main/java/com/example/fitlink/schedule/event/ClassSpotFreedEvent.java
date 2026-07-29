package com.example.fitlink.schedule.event;

/** Published when a class registration cancellation frees up a spot in a
 *  ClassSchedule. Kept independent of the waitlist package so schedule
 *  never depends on waitlist — waitlist listens for this instead. */
public record ClassSpotFreedEvent(Long classScheduleId) {}
