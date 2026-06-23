package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.AvailabilitySlotResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateAvailabilitySlotRequest;

import java.time.LocalDate;
import java.util.List;

public interface AvailabilityService {

    AvailabilitySlotResponse createSlot(Long coachProfileId, CreateAvailabilitySlotRequest request);

    /** US-05a — client views a coach's open slots before booking. */
    List<AvailabilitySlotResponse> listOpenSlots(Long coachProfileId, LocalDate fromDate);
}
