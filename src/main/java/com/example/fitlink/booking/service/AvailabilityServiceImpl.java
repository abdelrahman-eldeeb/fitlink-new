package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.*;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.common.exception.ConflictException;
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

@Service
@RequiredArgsConstructor
public class AvailabilityServiceImpl implements AvailabilityService {

    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final CoachProfileRepository     coachProfileRepository;

    /** A slot can be withdrawn until 6 hours before it starts, so a client
     *  browsing that slot isn't left with a same-morning withdrawal. */
    static final int CANCELLATION_NOTICE_HOURS = 6;

    @Override
    @Transactional
    public void cancelSlot(Long coachProfileId, Long slotId) {
        AvailabilitySlot slot = availabilitySlotRepository.findById(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Slot not found: " + slotId));

        if (!slot.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This slot doesn't belong to you.");
        }
        if (Boolean.TRUE.equals(slot.getIsBooked())) {
            throw new ConflictException(
                    "This slot is booked. Cancel the session itself rather than the slot.");
        }

        LocalDateTime start  = LocalDateTime.of(slot.getSlotDate(), slot.getStartTime());
        LocalDateTime cutoff = start.minusHours(CANCELLATION_NOTICE_HOURS);
        if (!LocalDateTime.now().isBefore(cutoff)) {
            throw new ConflictException(
                    "Slots can only be cancelled up to " + CANCELLATION_NOTICE_HOURS
                            + " hours before they start.");
        }

        availabilitySlotRepository.delete(slot);
    }

    @Override
    @Transactional
    public AvailabilitySlotResponse createSlot(Long coachProfileId,
                                               CreateAvailabilitySlotRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Coach not found: " + coachProfileId));

        if (availabilitySlotRepository.existsByCoachIdAndSlotDateAndStartTime(
                coachProfileId, request.slotDate(), request.startTime())) {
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
                        .isBooked(false)
                        .build());

        return toResponse(slot);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailabilitySlotResponse> listOpenSlots(Long coachProfileId, LocalDate fromDate) {
        // Use the later of fromDate and today so we never return already-past dates.
        // Within today, also filter by current time so past slots disappear in real time.
        LocalDate effectiveDate = fromDate != null && fromDate.isAfter(LocalDate.now())
                ? fromDate
                : LocalDate.now();
        return availabilitySlotRepository
                .findUpcomingOpenSlots(coachProfileId, effectiveDate, LocalTime.now())
                .stream()
                .map(this::toResponse)
                .toList();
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
        return availabilitySlotRepository
                .findUpcomingSlots(coachProfileId, effectiveDate, LocalTime.now())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private AvailabilitySlotResponse toResponse(AvailabilitySlot s) {
        return new AvailabilitySlotResponse(
                s.getId(),
                s.getSlotDate(),
                s.getStartTime(),
                s.getEndTime(),
                s.getIsBooked()
        );
    }
}