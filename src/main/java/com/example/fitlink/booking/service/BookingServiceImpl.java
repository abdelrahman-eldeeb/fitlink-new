package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.*;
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
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + request.clientProfileId()));

        AvailabilitySlot slot = availabilitySlotRepository.findById(request.availabilitySlotId())
                .orElseThrow(() -> new ResourceNotFoundException("Slot not found: " + request.availabilitySlotId()));

        if (Boolean.TRUE.equals(slot.getIsBooked())) {
            throw new ConflictException("This slot is already booked.");
        }

        slot.setIsBooked(true);
        availabilitySlotRepository.save(slot);

        // request.sessionType() is a String in the DTO — valueOf converts it to the enum.
        Booking booking = bookingRepository.save(Booking.builder()
                .client(client)
                .coach(slot.getCoach())
                .availabilitySlot(slot)
                .sessionType(SessionType.valueOf(request.sessionType()))
                .status(BookingStatus.CONFIRMED)
                .scheduledStart(LocalDateTime.of(slot.getSlotDate(), slot.getStartTime()))
                .scheduledEnd(LocalDateTime.of(slot.getSlotDate(), slot.getEndTime()))
                .price(request.price())
                .build());

        return toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse attachCalendarEvent(Long bookingId, AttachCalendarEventRequest request) {
        Booking booking = findBooking(bookingId);
        booking.setGoogleCalendarEventId(request.googleCalendarEventId());
        return toResponse(bookingRepository.save(booking));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listForClient(Long clientProfileId) {
        return bookingRepository.findByClientIdOrderByScheduledStartDesc(clientProfileId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listForCoach(Long coachProfileId) {
        return bookingRepository.findByCoachIdOrderByScheduledStartDesc(coachProfileId)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getById(Long bookingId) {
        return toResponse(findBooking(bookingId));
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
        bookingRepository.save(booking);
        // Free the slot via native SQL — safe regardless of lazy-loading state.
        availabilitySlotRepository.unBookByBookingId(bookingId);
        return toResponse(booking);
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

    // ── helpers ───────────────────────────────────────────────────────────────

    private Booking findBooking(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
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
