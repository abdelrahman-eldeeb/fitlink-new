package com.example.fitlink.workinghours.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.util.ApprovalGate;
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
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.auth.web.GymActing;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WorkingHoursService {

    private final WorkingHoursRepository workingHoursRepo;
    private final AvailabilitySlotRepository availabilitySlotRepo;
    private final CoachProfileRepository coachProfileRepo;
    private final PenaltyService penaltyService;

    /**
     * How far ahead bookable slots are generated.
     *
     * Slots are a materialised view of the working hours, not the schedule
     * itself, so the window has to be rolled forward as days pass — see
     * topUpRollingWindow(). Without that a coach's availability quietly drains
     * to nothing 28 days after they last saved their hours.
     */
    public static final int GENERATION_HORIZON_DAYS = 28;

    @Transactional(readOnly = true)
    public List<WorkingHoursResponse> getForCoach(Long coachProfileId) {
        return workingHoursRepo.findByCoachId(coachProfileId).stream()
                .map(this::toResponse).toList();
    }

    @Transactional
    public List<WorkingHoursResponse> setWorkingHours(Long coachProfileId, SetWorkingHoursRequest request) {
        CoachProfile coach = coachProfileRepo.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));

        // Publishing hours is what generates bookable slots, so it is the point
        // where an unapproved coach would start appearing to clients.
        ApprovalGate.requireApproved(coach, "publish availability");

        // Same debt gate as adding a single slot: a coach who owes money can't
        // publish a whole week of it either.
        if (penaltyService.coachHasUnpaidBalance(coachProfileId)) {
            throw new ConflictException(
                    "This coach has an unpaid penalty balance. It must be settled before "
                            + "working hours can be published.");
        }

        // A gym edits an affiliated coach's in-person week only. Online hours
        // are the coach's own business (owner, 2026-10-03): refused if sent,
        // and the stored ones are kept rather than wiped by the replace below.
        boolean gym = GymActing.isGymManager();
        if (gym && request.days().stream().anyMatch(d -> d.deliveryMode() != null
                && DeliveryMode.ONLINE.name().equalsIgnoreCase(d.deliveryMode()))) {
            throw new ConflictException(GymActing.ONLINE_IS_COACHS);
        }

        // The mirror image: a gym-affiliated coach schedules online only — the
        // gym owns their floor time — so their save replaces the online week
        // and keeps the gym's in-person one. It used to replace everything,
        // and a coach saving their evenings online wiped the gym's mornings.
        boolean affiliatedCoach = !gym && coach.getAffiliatedGym() != null
                && !"ADMIN".equals(callerRole());
        if (affiliatedCoach && request.days().stream().anyMatch(d -> d.deliveryMode() == null
                || DeliveryMode.IN_PERSON.name().equalsIgnoreCase(d.deliveryMode()))) {
            throw new ConflictException(
                    "Your gym sets your in-person hours. You can only set your online hours here.");
        }

        // deleteByCoachId is now a @Modifying JPQL query — must flush before
        // proceeding so the DELETE hits the DB before we re-insert.
        if (gym) workingHoursRepo.deleteByCoachIdAndMode(coachProfileId, DeliveryMode.IN_PERSON);
        else if (affiliatedCoach) workingHoursRepo.deleteByCoachIdAndMode(coachProfileId, DeliveryMode.ONLINE);
        else workingHoursRepo.deleteByCoachId(coachProfileId);
        workingHoursRepo.flush();

        List<WorkingHours> saved = request.days().stream().map(d -> {
            LocalTime start = LocalTime.parse(d.startTime());
            LocalTime end   = LocalTime.parse(d.endTime());
            int duration   = d.slotDurationMinutes() == null ? 60 : d.slotDurationMinutes();
            int maxClients = d.maxClientsPerSlot()   == null ? 1  : d.maxClientsPerSlot();

            if (!end.isAfter(start))
                throw new BadRequestException("A shift's end time must be after its start time.");
            if (duration < 5 || duration > 480)
                throw new BadRequestException("Slot length must be between 5 and 480 minutes.");
            if (maxClients < 1)
                throw new BadRequestException("A slot has to seat at least one client.");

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

        generateSlots(coach, saved, LocalDate.now(),
                LocalDate.now().plusDays(GENERATION_HORIZON_DAYS));

        // The whole week as stored — for a gym that includes the coach's
        // untouched online rows, the same answer GET would give.
        if (gym || affiliatedCoach) return getForCoach(coachProfileId);
        return saved.stream().map(this::toResponse).toList();
    }

    /**
     * Extends every coach's slots to the far edge of the rolling window.
     *
     * Existing slots are left untouched — generateSlots skips any start time
     * that already exists for that mode — so this only ever adds the newly
     * uncovered days at the end.
     */
    @Transactional
    public int topUpRollingWindow() {
        LocalDate from = LocalDate.now();
        LocalDate to   = from.plusDays(GENERATION_HORIZON_DAYS);

        Map<Long, List<WorkingHours>> byCoach = workingHoursRepo.findAll().stream()
                .collect(Collectors.groupingBy(wh -> wh.getCoach().getId()));

        int coaches = 0;
        for (List<WorkingHours> schedule : byCoach.values()) {
            if (schedule.isEmpty()) continue;
            generateSlots(schedule.get(0).getCoach(), schedule, from, to);
            coaches++;
        }
        return coaches;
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
                                    .existsByCoachIdAndSlotDateAndStartTimeAndMode(
                                            coach.getId(), date, slotStart, wh.getDeliveryMode());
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

    private WorkingHoursResponse toResponse(WorkingHours wh) {
        return new WorkingHoursResponse(
                wh.getId(), wh.getDayOfWeek().name(),
                wh.getStartTime().toString(), wh.getEndTime().toString(),
                wh.getSlotDurationMinutes(), wh.getMaxClientsPerSlot(),
                wh.getDeliveryMode().name());
    }

    /** The signed-in role, or null with no caller (the nightly top-up). */
    private static String callerRole() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        return authentication != null
                && authentication.getPrincipal() instanceof com.example.fitlink.auth.model.AuthenticatedUser me
                ? me.role().name() : null;
    }
}
