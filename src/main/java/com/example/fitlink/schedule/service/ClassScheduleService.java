package com.example.fitlink.schedule.service;

import com.example.fitlink.schedule.dto.ScheduleDtos.ClassScheduleResponse;
import com.example.fitlink.schedule.dto.ScheduleDtos.CreateClassScheduleRequest;

import java.time.LocalDate;
import java.util.List;

public interface ClassScheduleService {

    /** US-08 — gym creates a class with a defined slot capacity. */
    ClassScheduleResponse createClass(Long gymId, CreateClassScheduleRequest request);

    /** US-08 — clients view upcoming classes with real-time availability. */
    List<ClassScheduleResponse> listUpcomingForGym(Long gymId, LocalDate fromDate);

    /** Classes already run, most recent first. */
    List<ClassScheduleResponse> listCompletedForGym(Long gymId);

    /** Upcoming active classes across every gym — the client's browse feed. */
    List<ClassScheduleResponse> listUpcomingAcrossGyms(LocalDate fromDate, int limit);

    ClassScheduleResponse getById(Long classScheduleId);

    /** Not found, for the signed-in caller, when the class finished while still
     *  waiting for a new coach and they held no place in it (gym and admin
     *  excepted). Anything else passes. */
    void requireOpenable(com.example.fitlink.schedule.model.ClassSchedule schedule);

    /** Gym/coach edits capacity after the class is created. */
    ClassScheduleResponse updateTotalSlots(Long classScheduleId, int totalSlots);

    /** US-62a/US-62b — gym deactivates a class: active registrations are
     *  cancelled and refunded, the class drops out of client booking, and a
     *  flat penalty is charged to the gym if this happens within 2 hours of
     *  the class start time. */
    ClassScheduleResponse deactivate(Long classScheduleId, Long gymId);

    /** Gym assigns (or reassigns) a class to one of its coaches after creation.
     *  Passing a null coach clears the assignment. */
    ClassScheduleResponse assignCoach(Long gymId, Long classScheduleId, Long coachProfileId);

    /** US-57d — every class assigned to this coach. Assignment is immediate, so
     *  there is nothing here awaiting their answer. */
    List<ClassScheduleResponse> listForCoach(Long coachProfileId);
}
