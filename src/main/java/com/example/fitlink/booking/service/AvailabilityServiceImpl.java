package com.example.fitlink.booking.service;

import com.example.fitlink.common.util.ApprovalGate;
import com.example.fitlink.booking.dto.BookingDtos.*;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.sessiontype.service.SessionPricingResolver;
import com.example.fitlink.workinghours.model.DeliveryMode;
import com.example.fitlink.auth.web.GymActing;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AvailabilityServiceImpl implements AvailabilityService {

    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final CoachProfileRepository     coachProfileRepository;
    private final SlotCapacityService        slotCapacityService;
    private final SessionPricingResolver     sessionPricing;
    private final PenaltyService             penaltyService;

    /** A slot can be withdrawn until 6 hours before it starts, so a client
     *  browsing that slot isn't left with a same-morning withdrawal. */
    public static final int CANCELLATION_NOTICE_HOURS = 6;

    @Override
    @Transactional
    public void cancelSlot(Long coachProfileId, Long slotId) {
        AvailabilitySlot slot = requireOwnSlot(coachProfileId, slotId);

        if (slotCapacityService.seatsTaken(slotId) > 0) {
            throw new ConflictException(
                    "This slot is booked. Cancel the session itself rather than the slot.");
        }
        requireNoticeWindow(slot, "cancelled");

        availabilitySlotRepository.delete(slot);
    }

    @Override
    @Transactional
    public AvailabilitySlotResponse updateSlot(Long coachProfileId, Long slotId,
                                               UpdateAvailabilitySlotRequest request) {
        AvailabilitySlot slot = requireOwnSlot(coachProfileId, slotId);
        int taken = slotCapacityService.seatsTaken(slotId);

        boolean retiming = (request.startTime() != null && !request.startTime().equals(slot.getStartTime()))
                || (request.endTime() != null && !request.endTime().equals(slot.getEndTime()));
        if (retiming) {
            // Moving a slot somebody has booked would silently move their
            // session — that's what a reschedule request is for.
            if (taken > 0) {
                throw new ConflictException(
                        "This slot is booked. Reschedule the session instead of retiming the slot.");
            }
            requireNoticeWindow(slot, "changed");

            LocalTime start = request.startTime() != null ? request.startTime() : slot.getStartTime();
            LocalTime end   = request.endTime()   != null ? request.endTime()   : slot.getEndTime();
            if (!end.isAfter(start)) {
                throw new BadRequestException("End time must be after start time.");
            }
            if (!start.equals(slot.getStartTime())
                    && availabilitySlotRepository.existsByCoachIdAndSlotDateAndStartTimeAndMode(
                            coachProfileId, slot.getSlotDate(), start, slot.getDeliveryMode())) {
                throw new ConflictException(
                        "There's already a slot for this coach at " + slot.getSlotDate() + " " + start);
            }
            slot.setStartTime(start);
            slot.setEndTime(end);
        }

        if (request.maxClients() != null) {
            int max = request.maxClients();
            if (max < 1) {
                throw new BadRequestException("A slot has to seat at least one client.");
            }
            // Raising capacity is always safe. Lowering it below the people
            // already in would mean un-booking somebody.
            if (max < taken) {
                throw new ConflictException(
                        "This slot already has " + taken + " booked — it can't be capped below that.");
            }
            slot.setMaxClients(max);
        }

        AvailabilitySlot saved = availabilitySlotRepository.save(slot);
        slotCapacityService.refreshFullFlag(saved);
        return toResponse(saved, taken);
    }

    /**
     * Which modes a coach may publish for themselves.
     *
     * An independent coach runs their own diary, so they add in-person and
     * online slots separately, as they choose. A gym-affiliated coach only adds
     * online: their in-person hours are the gym's to schedule (the gym generates
     * them from working hours), and letting the coach add in-person slots on top
     * would put two owners on the same physical calendar.
     */
    private DeliveryMode resolveDeliveryMode(CoachProfile coach, String requested) {
        boolean gymAffiliated = coach.getAffiliatedGym() != null;

        if (requested == null) {
            return gymAffiliated ? DeliveryMode.ONLINE : DeliveryMode.IN_PERSON;
        }

        DeliveryMode mode;
        try {
            mode = DeliveryMode.valueOf(requested.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Delivery mode must be IN_PERSON or ONLINE.");
        }

        if (gymAffiliated && mode == DeliveryMode.IN_PERSON) {
            throw new ConflictException(
                    "Your gym schedules your in-person sessions. You can add online slots here.");
        }
        return mode;
    }

    private AvailabilitySlot requireOwnSlot(Long coachProfileId, Long slotId) {
        AvailabilitySlot slot = availabilitySlotRepository.findById(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Slot not found: " + slotId));
        if (!slot.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This slot doesn't belong to you.");
        }
        return slot;
    }

    private void requireNoticeWindow(AvailabilitySlot slot, String verb) {
        LocalDateTime start  = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime cutoff = start.minusHours(CANCELLATION_NOTICE_HOURS);
        if (!LocalDateTime.now().isBefore(cutoff)) {
            throw new ConflictException(
                    "Slots can only be " + verb + " up to " + CANCELLATION_NOTICE_HOURS
                            + " hours before they start.");
        }
    }

    @Override
    @Transactional
    public AvailabilitySlotResponse createSlot(Long coachProfileId,
                                               CreateAvailabilitySlotRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach not found: " + coachProfileId));

        // Working hours were already gated; a slot added by hand was not
        // (audit 2026-09-18, FL-10).
        ApprovalGate.requireApproved(coach, "publish availability");

        // Debt stops the platform for a coach exactly as it does for a client:
        // no new availability until what they owe is cleared.
        if (penaltyService.coachHasUnpaidBalance(coachProfileId)) {
            throw new ConflictException(
                    "You have an unpaid penalty balance. Settle it before publishing availability.");
        }

        DeliveryMode mode = resolveDeliveryMode(coach, request.deliveryMode());
        if (mode == DeliveryMode.ONLINE && GymActing.isGymManager()) {
            throw new ConflictException(GymActing.ONLINE_IS_COACHS);
        }

        // A slot with no price is unbookable and invisible in search, so it is
        // refused at the point of creation rather than published as a slot that
        // silently goes nowhere. Checked per mode: online and in-person are
        // priced separately, so pricing one does not license the other.
        if (!sessionPricing.isPricedFor(coach, mode)) {
            throw new ConflictException(
                    "Set your " + sessionPricing.priceLabelFor(mode)
                            + " price before publishing availability.");
        }

        // Duplicate check is per mode: in-person and online are independent
        // schedules and may run at the same time, so an online 09:00 does not
        // collide with an in-person 09:00.
        if (availabilitySlotRepository.existsByCoachIdAndSlotDateAndStartTimeAndMode(
                coachProfileId, request.slotDate(), request.startTime(), mode)) {
            throw new ConflictException(
                    "A slot already exists for this coach at " + request.slotDate()
                            + " " + request.startTime());
        }

        AvailabilitySlot slot = availabilitySlotRepository.save(
                AvailabilitySlot.builder()
                        .coach(coach)
                        .slotDate(request.slotDate())
                        .startTime(request.startTime())
                        .endTime(request.endTime())
                        .maxClients(request.maxClients() == null ? 1 : Math.max(1, request.maxClients()))
                        .deliveryMode(mode)
                        .isBooked(false)
                        .build());

        return toResponse(slot, 0);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailabilitySlotResponse> listOpenSlots(Long coachProfileId, LocalDate fromDate) {
        // Use the later of fromDate and today so we never return already-past dates.
        // Within today, also filter by current time so past slots disappear in real time.
        LocalDate effectiveDate = fromDate != null && fromDate.isAfter(LocalDate.now())
                ? fromDate
                : LocalDate.now();
        return withSeatCounts(withinNoticeWindow(coachProfileId, availabilitySlotRepository
                .findUpcomingOpenSlots(coachProfileId, effectiveDate, LocalTime.now())));
    }

    /** US-43a — same as listOpenSlots but includes booked slots too, so the
     *  client can see a taken slot and join its waitlist instead of only
     *  ever seeing open ones. */
    @Override
    @Transactional(readOnly = true)
    public List<AvailabilitySlotResponse> listUpcomingSlots(Long coachProfileId, LocalDate fromDate) {
        LocalDate effectiveDate = fromDate != null && fromDate.isAfter(LocalDate.now())
                ? fromDate
                : LocalDate.now();
        // Same notice filter: a slot too soon to book is also too soon to be
        // worth joining a waitlist for.
        return withSeatCounts(withinNoticeWindow(coachProfileId, availabilitySlotRepository
                .findUpcomingSlots(coachProfileId, effectiveDate, LocalTime.now())));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * US-44 — drop slots that start sooner than the coach's minimum notice.
     *
     * BookingServiceImpl already refuses such a booking, but refusing it at the
     * point of purchase means the client picked a time, went to confirm, and
     * only then found out it was never available. Filtering here removes it
     * from every list at once — the coach's profile, the standalone slot
     * picker, anything else that reads these — rather than each caller
     * remembering to apply the rule and one of them (BookSlot) not.
     *
     * A null minimum means no notice required, so nothing is dropped.
     */
    private List<AvailabilitySlot> withinNoticeWindow(Long coachProfileId, List<AvailabilitySlot> slots) {
        Integer minNoticeHours = coachProfileRepository.findById(coachProfileId)
                .map(CoachProfile::getMinNoticeHours)
                .orElse(null);
        if (minNoticeHours == null || minNoticeHours <= 0) return slots;

        LocalDateTime earliest = LocalDateTime.now().plusHours(minNoticeHours);
        return slots.stream()
                .filter(s -> !LocalDateTime.of(s.getSlotDate(), s.getStartTime()).isBefore(earliest))
                .toList();
    }

    /** One seat-count query for the whole list rather than one per slot. */
    private List<AvailabilitySlotResponse> withSeatCounts(List<AvailabilitySlot> slots) {
        Map<Long, Integer> taken = slotCapacityService.seatsTakenBySlot(
                slots.stream().map(AvailabilitySlot::getId).toList());
        return slots.stream()
                .map(s -> toResponse(s, taken.getOrDefault(s.getId(), 0)))
                .toList();
    }

    private AvailabilitySlotResponse toResponse(AvailabilitySlot s, int bookedCount) {
        return new AvailabilitySlotResponse(
                s.getId(),
                s.getSlotDate(),
                s.getStartTime(),
                s.getEndTime(),
                s.getIsBooked(),
                slotCapacityService.capacityOf(s),
                bookedCount,
                s.getDeliveryMode().name()
        );
    }
}