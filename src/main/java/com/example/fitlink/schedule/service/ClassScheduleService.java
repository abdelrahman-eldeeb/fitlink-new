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

    /** US-57d — every class assigned to this coach, pending and accepted. */
    List<ClassScheduleResponse> listForCoach(Long coachProfileId);

    /** US-57d — coach commits to running an assigned class. */
    ClassScheduleResponse acceptAssignment(Long classScheduleId, Long coachProfileId);

    /** US-57d — coach declines: the class is unassigned and returns to the gym. */
    ClassScheduleResponse rejectAssignment(Long classScheduleId, Long coachProfileId);
}
