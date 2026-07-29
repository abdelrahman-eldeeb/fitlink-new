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

    ClassScheduleResponse getById(Long classScheduleId);

    /** Gym/coach edits capacity after the class is created. */
    ClassScheduleResponse updateTotalSlots(Long classScheduleId, int totalSlots);

    /** US-62a/US-62b — gym deactivates a class: active registrations are
     *  cancelled and refunded, the class drops out of client booking, and a
     *  flat penalty is charged to the gym if this happens within 2 hours of
     *  the class start time. */
    ClassScheduleResponse deactivate(Long classScheduleId, Long gymId);
}
