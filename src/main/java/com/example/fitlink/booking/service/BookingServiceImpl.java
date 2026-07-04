package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.AttachCalendarEventRequest;
import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * US-05a (create) and US-05b (calendar sync). The most important line in
 * this whole file is the isBooked check in createBooking() below - that's
 * the entire double-booking prevention mechanism.
 */
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client profile not found: " + request.clientProfileId()));

        AvailabilitySlot slot = availabilitySlotRepository.findById(request.availabilitySlotId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Slot not found: " + request.availabilitySlotId()));

        // This is THE check that prevents two clients booking the same slot.
        // Boolean.TRUE.equals(...) instead of slot.getIsBooked() directly
        // because the field is a Boolean (nullable object), not a primitive
        // boolean - calling .equals() avoids a NullPointerException if it
        // were ever null.
        if (Boolean.TRUE.equals(slot.getIsBooked())) {
            throw new ConflictException("This slot has already been booked.");
        }

        SessionType sessionType;
        try {
            sessionType = SessionType.valueOf(request.sessionType());
        } catch (IllegalArgumentException ex) {
            throw new ConflictException("sessionType must be IN_PERSON or ONLINE.");
        }

        // Flip the slot to booked BEFORE creating the Booking row - both
        // happen inside the same @Transactional method, so if anything
        // below fails, this flip rolls back too (no orphaned "booked" slot
        // with no actual Booking).
        slot.setIsBooked(true);
        availabilitySlotRepository.save(slot);

        // coach comes from the slot, not from the request - a client never
        // gets to pick "any coach," only a specific slot that coach already
        // opened up (see AvailabilityService).
        Booking booking = bookingRepository.save(Booking.builder()
                .client(client)
                .coach(slot.getCoach())
                .slot(slot)
                .sessionType(sessionType)
                .status(BookingStatus.CONFIRMED)
                .scheduledStart(LocalDateTime.of(slot.getSlotDate(), slot.getStartTime()))
                .scheduledEnd(LocalDateTime.of(slot.getSlotDate(), slot.getEndTime()))
                .price(request.price())
                .build());

        return toResponse(booking);
    }

    /** US-05b - this method doesn't call Google Calendar itself. The real
     *  flow is: createBooking() returns -> some other part of the system
     *  (not built yet) calls the actual Google Calendar API -> THEN this
     *  method gets called with whatever event id Google handed back, just
     *  to persist it against the booking. */
    @Override
    @Transactional
    public BookingResponse attachCalendarEvent(Long bookingId, AttachCalendarEventRequest request) {
        Booking booking = findBooking(bookingId);
        booking.setGoogleCalendarEventId(request.googleCalendarEventId());
        bookingRepository.save(booking);
        return toResponse(booking);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listForClient(Long clientProfileId) {
        return bookingRepository.findByClientIdOrderByScheduledStartDesc(clientProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listForCoach(Long coachProfileId) {
        return bookingRepository.findByCoachIdOrderByScheduledStartDesc(coachProfileId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getById(Long bookingId) {
        return toResponse(findBooking(bookingId));
    }

    private Booking findBooking(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    @Override
    @Transactional
    public BookingResponse cancelBooking(Long bookingId) {
        Booking booking = findBooking(bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("Only confirmed bookings can be cancelled.");
        }
        if (booking.getScheduledStart().isBefore(LocalDateTime.now())) {
            throw new ConflictException("Cannot cancel a booking that has already started.");
        }
        booking.setStatus(BookingStatus.CANCELLED);
        // Free up the slot so another client can book it
        AvailabilitySlot slot = booking.getAvailabilitySlot();
        slot.setIsBooked(false);
        availabilitySlotRepository.save(slot);
        return toResponse(bookingRepository.save(booking));
    }

    @Override
    @Transactional
    public BookingResponse completeBooking(Long bookingId) {
        Booking booking = findBooking(bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("Only confirmed bookings can be marked as completed.");
        }
        booking.setStatus(BookingStatus.COMPLETED);
        return toResponse(bookingRepository.save(booking));
    }

    private BookingResponse toResponse(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getClient().getId(),
                booking.getCoach().getId(),
                booking.getSessionType().name(),
                booking.getStatus().name(),
                booking.getScheduledStart(),
                booking.getScheduledEnd(),
                booking.getPrice(),
                booking.getGoogleCalendarEventId()
        );
    }
}
