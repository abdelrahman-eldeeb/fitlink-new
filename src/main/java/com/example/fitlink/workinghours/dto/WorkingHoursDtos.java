package com.example.fitlink.workinghours.dto;

import java.util.List;

public final class WorkingHoursDtos {
    private WorkingHoursDtos() {}

    /**
     * One entry per working day per delivery mode — a coach who works mornings
     * in person and evenings online sends two entries for that day.
     *
     * slotDurationMinutes replaces the old slotsPerHour: a shift is divided into
     * slots of that length, and if the last one doesn't fit, it is generated
     * with whatever time is actually left rather than dropped.
     */
    public record SetWorkingHoursRequest(List<WorkingDayEntry> days) {
        public record WorkingDayEntry(
                String dayOfWeek,
                String startTime,  // "HH:mm"
                String endTime,    // "HH:mm"
                Integer slotDurationMinutes,
                Integer maxClientsPerSlot,
                String deliveryMode   // "IN_PERSON" | "ONLINE"; defaults to IN_PERSON
        ) {}
    }

    public record WorkingHoursResponse(
            Long id,
            String dayOfWeek,
            String startTime,
            String endTime,
            int slotDurationMinutes,
            int maxClientsPerSlot,
            String deliveryMode
    ) {}
}
