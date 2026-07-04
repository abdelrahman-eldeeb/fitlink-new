package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.AttachCalendarEventRequest;
import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;

import java.util.List;

public interface BookingService {

    /** US-05a — confirms instantly within the app; slot is flipped to booked. */
    BookingResponse createBooking(CreateBookingRequest request);

    /** US-05b — called once the Google Calendar event has been created for both parties. */
    BookingResponse attachCalendarEvent(Long bookingId, AttachCalendarEventRequest request);

    List<BookingResponse> listForClient(Long clientProfileId);

    List<BookingResponse> listForCoach(Long coachProfileId);

    BookingResponse getById(Long bookingId);

    BookingResponse cancelBooking(Long bookingId);

    BookingResponse completeBooking(Long bookingId);
}
