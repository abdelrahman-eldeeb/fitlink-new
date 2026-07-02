package com.example.fitlink.workinghours.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.workinghours.dto.WorkingHoursDtos.*;
import com.example.fitlink.workinghours.model.DayOfWeek;
import com.example.fitlink.workinghours.model.WorkingHours;
import com.example.fitlink.workinghours.repository.WorkingHoursRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WorkingHoursService {

    private final WorkingHoursRepository workingHoursRepo;
    private final AvailabilitySlotRepository availabilitySlotRepo;
    private final CoachProfileRepository coachProfileRepo;

    @Transactional(readOnly = true)
    public List<WorkingHoursResponse> getForCoach(Long coachProfileId) {
        return workingHoursRepo.findByCoachId(coachProfileId).stream()
                .map(this::toResponse).toList();
    }

    /**
     * Saves the coach's weekly working hours and then auto-generates
     * availability_slots for each matching day in the next 28 days.
     * Each existing slot for those dates is skipped (idempotent).
     */
    @Transactional
    public List<WorkingHoursResponse> setWorkingHours(Long coachProfileId, SetWorkingHoursRequest request) {
        CoachProfile coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        // Replace the coach's weekly schedule entirely.
        workingHoursRepo.deleteByCoachId(coachProfileId);

        List<WorkingHours> saved = request.days().stream().map(d -> {
            LocalTime start = LocalTime.parse(d.startTime());
            LocalTime end = LocalTime.parse(d.endTime());
            int sph = d.slotsPerHour() == null ? 1 : d.slotsPerHour();
            int maxClients = d.maxClientsPerSlot() == null ? 1 : d.maxClientsPerSlot();
            return workingHoursRepo.save(WorkingHours.builder()
                    .coach(coach)
                    .dayOfWeek(DayOfWeek.valueOf(d.dayOfWeek().toUpperCase()))
                    .startTime(start)
                    .endTime(end)
                    .slotsPerHour(sph)
                    .maxClientsPerSlot(maxClients)
                    .build());
        }).toList();

        // Generate slots for the next 4 weeks.
        generateSlots(coach, saved, LocalDate.now(), LocalDate.now().plusDays(28));

        return saved.stream().map(this::toResponse).toList();
    }

    private void generateSlots(CoachProfile coach, List<WorkingHours> schedule,
                                 LocalDate from, LocalDate to) {
        List<AvailabilitySlot> toCreate = new ArrayList<>();
        LocalDate cursor = from;

        while (!cursor.isAfter(to)) {
            final LocalDate date = cursor;
            // Match the cursor's day to any working-hours entry.
            DayOfWeek dow = DayOfWeek.valueOf(date.getDayOfWeek().name());
            schedule.stream()
                    .filter(wh -> wh.getDayOfWeek() == dow)
                    .forEach(wh -> {
                        int minutesPerSlot = 60 / wh.getSlotsPerHour();
                        LocalTime cursor2 = wh.getStartTime();
                        while (cursor2.plusMinutes(minutesPerSlot).compareTo(wh.getEndTime()) <= 0) {
                            LocalTime slotStart = cursor2;
                            LocalTime slotEnd = cursor2.plusMinutes(minutesPerSlot);
                            // Only create if a slot for this exact date+time doesn't exist yet.
                            boolean exists = availabilitySlotRepo
                                    .existsByCoachIdAndSlotDateAndStartTime(
                                            coach.getId(), date, slotStart);
                            if (!exists) {
                                toCreate.add(AvailabilitySlot.builder()
                                        .coach(coach)
                                        .slotDate(date)
                                        .startTime(slotStart)
                                        .endTime(slotEnd)
                                        .maxClients(wh.getMaxClientsPerSlot())
                                        .isBooked(false)
                                        .build());
                            }
                            cursor2 = slotEnd;
                        }
                    });
            cursor = cursor.plusDays(1);
        }

        availabilitySlotRepo.saveAll(toCreate);
    }

    private WorkingHoursResponse toResponse(WorkingHours wh) {
        return new WorkingHoursResponse(
                wh.getId(), wh.getDayOfWeek().name(),
                wh.getStartTime().toString(), wh.getEndTime().toString(),
                wh.getSlotsPerHour(), wh.getMaxClientsPerSlot()
        );
    }
}
