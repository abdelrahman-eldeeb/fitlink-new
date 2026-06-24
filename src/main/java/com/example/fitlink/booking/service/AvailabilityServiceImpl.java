package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.AvailabilitySlotResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateAvailabilitySlotRequest;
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
import java.util.List;

@Service
@RequiredArgsConstructor
public class AvailabilityServiceImpl implements AvailabilityService {

    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final CoachProfileRepository coachProfileRepository;

    @Override
    @Transactional
    public AvailabilitySlotResponse createSlot(Long coachProfileId, CreateAvailabilitySlotRequest request) {
        CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Coach profile not found: " + coachProfileId));

        if (!request.endTime().isAfter(request.startTime())) {
            throw new ConflictException("Slot end time must be after start time.");
        }

        AvailabilitySlot slot = availabilitySlotRepository.save(AvailabilitySlot.builder()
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
        LocalDate from = fromDate == null ? LocalDate.now() : fromDate;
        return availabilitySlotRepository
                .findByCoachIdAndIsBookedFalseAndSlotDateGreaterThanEqualOrderBySlotDateAscStartTimeAsc(
                        coachProfileId, from)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private AvailabilitySlotResponse toResponse(AvailabilitySlot slot) {
        return new AvailabilitySlotResponse(slot.getId(), slot.getSlotDate(), slot.getStartTime(), slot.getEndTime());
    }
}
