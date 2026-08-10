package com.example.fitlink.schedule.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public final class ScheduleDtos {
    private ScheduleDtos() {}

    public record CreateClassScheduleRequest(
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            int totalSlots,
            Long coachProfileId,
            BigDecimal priceEgp           // ← new: set by gym at creation time
    ) {}

    public record ClassScheduleResponse(
            Long id,
            String className,
            LocalDate classDate,
            LocalTime startTime,
            LocalTime endTime,
            int totalSlots,
            int availableSlots,
            BigDecimal priceEgp,          // ← new: shown in client browse + bookings
            Long coachProfileId,
            String coachFullName,
            Boolean isActive,             // US-62a — false once the gym deactivates it
            String coachAssignmentStatus, // US-57d — "PENDING" | "ACCEPTED", null if unassigned
            String gymName,               // shown on the coach's own My Classes list
            Long gymId                    // needed to link a browse card to its gym
    ) {}

    /** paymentMethod is "VISA" | "CASH"; null means VISA. A CASH registration is
     *  held PENDING until the gym confirms the money arrived. */
    /** Null coachProfileId unassigns the class. */
    public record AssignClassCoachRequest(Long coachProfileId) {}

    public record RegisterForClassRequest(Long clientProfileId, String promoCode,
                                          String paymentMethod) {}

    public record ClientClassRegistrationResponse(
            Long id,
            Long classScheduleId,
            String className,
            String classDate,
            String startTime,
            String endTime,
            String gymName,
            String status,
            /** US-57c — the coach who ran the class, so the client can see who
             *  their class rating also credits. Null for an unassigned class. */
            Long coachProfileId,
            String coachName,
            /** Needed to ask whether this client has a written review left for
             *  the gym before offering them the review box. */
            Long gymId
    ) {}

    /** Roster entry — who's registered for a gym's class, from the gym's side. */
    public record ClassRegistrantResponse(
            Long registrationId,
            Long clientProfileId,
            String clientFullName,
            String clientPhoneNumber,
            String status
    ) {}
}
