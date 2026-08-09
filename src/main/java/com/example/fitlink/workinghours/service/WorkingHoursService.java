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
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WorkingHoursService {

    private final WorkingHoursRepository workingHoursRepo;
    private final AvailabilitySlotRepository availabilitySlotRepo;
    private final CoachProfileRepository coachProfileRepo;
    private final PenaltyService penaltyService;

    @Transactional(readOnly = true)
    public List<WorkingHoursResponse> getForCoach(Long coachProfileId) {
        return workingHoursRepo.findByCoachId(coachProfileId).stream()
                .map(this::toResponse).toList();
    }

    @Transactional
    public List<WorkingHoursResponse> setWorkingHours(Long coachProfileId, SetWorkingHoursRequest request) {
        CoachProfile coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        // Same debt gate as adding a single slot: a coach who owes money can't
        // publish a whole week of it either.
        if (penaltyService.coachHasUnpaidBalance(coachProfileId)) {
            throw new ConflictException(
                    "This coach has an unpaid penalty balance. It must be settled before "
                            + "working hours can be published.");
        }

        // deleteByCoachId is now a @Modifying JPQL query — must flush before
        // proceeding so the DELETE hits the DB before we re-insert.
        workingHoursRepo.deleteByCoachId(coachProfileId);
        workingHoursRepo.flush();

        validateNoOverlap(request);

        List<WorkingHours> saved = request.days().stream().map(d -> {
            LocalTime start = LocalTime.parse(d.startTime());
            LocalTime end   = LocalTime.parse(d.endTime());
            int duration   = d.slotDurationMinutes() == null ? 60 : d.slotDurationMinutes();
            int maxClients = d.maxClientsPerSlot()   == null ? 1  : d.maxClientsPerSlot();

            if (!end.isAfter(start))
                throw new ConflictException("A shift's end time must be after its start time.");
            if (duration < 5 || duration > 480)
                throw new ConflictException("Slot length must be between 5 and 480 minutes.");
            if (maxClients < 1)
                throw new ConflictException("A slot has to seat at least one client.");

            return workingHoursRepo.save(WorkingHours.builder()
                    .coach(coach)
                    // Bug fix: use our custom DayOfWeek enum explicitly.
                    // date.getDayOfWeek() returns java.time.DayOfWeek, whose
                    // .name() returns the same string ("MONDAY" etc.), but
                    // naming it explicitly avoids any import-order ambiguity.
                    .dayOfWeek(DayOfWeek.valueOf(d.dayOfWeek().toUpperCase()))
                    .startTime(start)
                    .endTime(end)
                    .slotDurationMinutes(duration)
                    .maxClientsPerSlot(maxClients)
                    .deliveryMode(d.deliveryMode() == null
                            ? DeliveryMode.IN_PERSON
                            : DeliveryMode.valueOf(d.deliveryMode().toUpperCase()))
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
                        int minutesPerSlot = wh.getSlotDurationMinutes();
                        LocalTime shiftEnd = wh.getEndTime();
                        LocalTime slotCursor = wh.getStartTime();

                        // Walk the shift in fixed-length steps. The loop stops
                        // when less than a full slot is left, and the remainder
                        // is then emitted as a shorter final slot rather than
                        // discarded: a 45-minute slot length across 09:30-10:00
                        // produces 09:30-10:00, not nothing.
                        while (slotCursor.isBefore(shiftEnd)) {
                            LocalTime slotStart = slotCursor;
                            LocalTime slotEnd   = slotStart.plusMinutes(minutesPerSlot);
                            if (slotEnd.isAfter(shiftEnd) || slotEnd.equals(LocalTime.MIDNIGHT)) {
                                slotEnd = shiftEnd;   // short final slot
                            }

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
                                        .deliveryMode(wh.getDeliveryMode())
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

    /**
     * Online and in-person shifts are separate schedules, but they share one
     * coach: nobody can take an online client and an in-person client at the
     * same moment. Overlapping shifts on the same day are rejected here rather
     * than silently losing slots to the duplicate-start-time check later.
     */
    private void validateNoOverlap(SetWorkingHoursRequest request) {
        List<SetWorkingHoursRequest.WorkingDayEntry> days = request.days();
        for (int i = 0; i < days.size(); i++) {
            for (int j = i + 1; j < days.size(); j++) {
                var a = days.get(i);
                var b = days.get(j);
                if (!a.dayOfWeek().equalsIgnoreCase(b.dayOfWeek())) continue;

                LocalTime aStart = LocalTime.parse(a.startTime());
                LocalTime aEnd   = LocalTime.parse(a.endTime());
                LocalTime bStart = LocalTime.parse(b.startTime());
                LocalTime bEnd   = LocalTime.parse(b.endTime());

                if (aStart.isBefore(bEnd) && bStart.isBefore(aEnd)) {
                    throw new ConflictException(
                            "Your " + a.dayOfWeek().toLowerCase() + " shifts overlap. "
                            + "Online and in-person hours can't run at the same time.");
                }
            }
        }
    }

    private WorkingHoursResponse toResponse(WorkingHours wh) {
        return new WorkingHoursResponse(
                wh.getId(), wh.getDayOfWeek().name(),
                wh.getStartTime().toString(), wh.getEndTime().toString(),
                wh.getSlotDurationMinutes(), wh.getMaxClientsPerSlot(),
                wh.getDeliveryMode().name());
    }
}
