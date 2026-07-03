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

    @Transactional
    public List<WorkingHoursResponse> setWorkingHours(Long coachProfileId, SetWorkingHoursRequest request) {
        CoachProfile coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        // deleteByCoachId is now a @Modifying JPQL query — must flush before
        // proceeding so the DELETE hits the DB before we re-insert.
        workingHoursRepo.deleteByCoachId(coachProfileId);
        workingHoursRepo.flush();

        List<WorkingHours> saved = request.days().stream().map(d -> {
            LocalTime start = LocalTime.parse(d.startTime());
            LocalTime end   = LocalTime.parse(d.endTime());
            int sph        = d.slotsPerHour()       == null ? 1 : d.slotsPerHour();
            int maxClients = d.maxClientsPerSlot()   == null ? 1 : d.maxClientsPerSlot();
            return workingHoursRepo.save(WorkingHours.builder()
                    .coach(coach)
                    // Bug fix: use our custom DayOfWeek enum explicitly.
                    // date.getDayOfWeek() returns java.time.DayOfWeek, whose
                    // .name() returns the same string ("MONDAY" etc.), but
                    // naming it explicitly avoids any import-order ambiguity.
                    .dayOfWeek(DayOfWeek.valueOf(d.dayOfWeek().toUpperCase()))
                    .startTime(start)
                    .endTime(end)
                    .slotsPerHour(sph)
                    .maxClientsPerSlot(maxClients)
                    .build());
        }).toList();

        generateSlots(coach, saved, LocalDate.now(), LocalDate.now().plusDays(28));

        return saved.stream().map(this::toResponse).toList();
    }

    private void generateSlots(CoachProfile coach,
                                List<WorkingHours> schedule,
                                LocalDate from, LocalDate to) {
        List<AvailabilitySlot> toCreate = new ArrayList<>();
        LocalDate cursor = from;

        while (!cursor.isAfter(to)) {
            final LocalDate date = cursor;
            // Use java.time.DayOfWeek to get the day name, then convert to
            // our custom enum. Fully qualified to eliminate any ambiguity.
            String dayName = date.getDayOfWeek().name();   // java.time.DayOfWeek
            DayOfWeek dow  = DayOfWeek.valueOf(dayName);   // our custom enum

            schedule.stream()
                    .filter(wh -> wh.getDayOfWeek() == dow)
                    .forEach(wh -> {
                        int minutesPerSlot = 60 / wh.getSlotsPerHour();
                        LocalTime slotCursor = wh.getStartTime();

                        while (!slotCursor.plusMinutes(minutesPerSlot).isAfter(wh.getEndTime())) {
                            LocalTime slotStart = slotCursor;
                            LocalTime slotEnd   = slotCursor.plusMinutes(minutesPerSlot);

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
                            slotCursor = slotEnd;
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
                wh.getSlotsPerHour(), wh.getMaxClientsPerSlot());
    }
}
