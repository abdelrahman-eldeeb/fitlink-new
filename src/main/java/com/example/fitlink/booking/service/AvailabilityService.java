package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.AvailabilitySlotResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateAvailabilitySlotRequest;
import com.example.fitlink.booking.dto.BookingDtos.UpdateAvailabilitySlotRequest;

import java.time.LocalDate;
import java.util.List;

public interface AvailabilityService {

    AvailabilitySlotResponse createSlot(Long coachProfileId, CreateAvailabilitySlotRequest request);

    /** US-05a — client views a coach's open slots before booking. */
    List<AvailabilitySlotResponse> listOpenSlots(Long coachProfileId, LocalDate fromDate);

    /** US-43a — same window, but includes booked slots too (for waitlisting). */
    List<AvailabilitySlotResponse> listUpcomingSlots(Long coachProfileId, LocalDate fromDate);

    /** Retimes a slot or changes how many clients it seats, under the same
     *  notice rule as cancelling it. */
    AvailabilitySlotResponse updateSlot(Long coachProfileId, Long slotId,
                                        UpdateAvailabilitySlotRequest request);

    /** Coach withdraws an unbooked slot. Closes at 04:00 on the slot's own day,
     *  so clients aren't left with same-morning withdrawals. */
    void cancelSlot(Long coachProfileId, Long slotId);
}
