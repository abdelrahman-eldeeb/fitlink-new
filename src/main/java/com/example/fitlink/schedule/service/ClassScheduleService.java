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
}
