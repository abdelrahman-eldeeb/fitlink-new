package com.example.fitlink.workinghours.dto;

import java.util.List;

public final class WorkingHoursDtos {
    private WorkingHoursDtos() {}

    /** One entry per working day. slotsPerHour controls granularity:
     *  1 = hourly (60-min slots), 2 = half-hourly (30-min), etc. */
    public record SetWorkingHoursRequest(List<WorkingDayEntry> days) {
        public record WorkingDayEntry(
                String dayOfWeek,
                String startTime,  // "HH:mm"
                String endTime,    // "HH:mm"
                Integer slotsPerHour,
                Integer maxClientsPerSlot
        ) {}
    }

    public record WorkingHoursResponse(
            Long id,
            String dayOfWeek,
            String startTime,
            String endTime,
            int slotsPerHour,
            int maxClientsPerSlot
    ) {}
}
