package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.AttachCalendarEventRequest;
import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.dto.BookingDtos.SaveSessionNoteRequest;
import com.example.fitlink.booking.dto.BookingDtos.SessionNoteResponse;

import java.util.List;

public interface BookingService {

    /** US-05a — confirms instantly within the app; slot is flipped to booked. */
    BookingResponse createBooking(CreateBookingRequest request);

    /** US-05b — called once the Google Calendar event has been created for both parties. */
    BookingResponse attachCalendarEvent(Long bookingId, AttachCalendarEventRequest request);

    List<BookingResponse> listForClient(Long clientProfileId,
            org.springframework.data.domain.Pageable pageable);

    List<BookingResponse> listForCoach(Long coachProfileId,
            org.springframework.data.domain.Pageable pageable);

    BookingResponse getById(Long bookingId);

    BookingResponse cancelBooking(Long bookingId);

    /** US-58a/US-58b — coach-initiated cancellation: always refunds the
     *  client in full and always debits/strikes the coach, unlike the
     *  client-initiated path which only penalizes lateness. */
    BookingResponse coachCancelBooking(Long bookingId, Long coachProfileId);

    /** completedBy is "COACH" (manual) or "SYSTEM" (auto-completion timeout).
     *  Internal callers only — the scheduler and admin. Anything reachable by a
     *  signed-in coach goes through {@link #completeBookingAsCoach} so the
     *  booking is checked against whoever is actually asking. */
    BookingResponse completeBooking(Long bookingId, String completedBy);

    /** The same, for a named coach completing their own session. Refuses a
     *  booking that isn't theirs; completedBy is always "COACH". */
    BookingResponse completeBookingAsCoach(Long bookingId, Long coachProfileId);

    /** US-20 — upsert-by-booking, coach-only. */
    SessionNoteResponse saveSessionNote(Long bookingId, Long coachProfileId, SaveSessionNoteRequest request);

    SessionNoteResponse getSessionNote(Long bookingId, Long coachProfileId);

    /** "Random coach" gym-generated bookings awaiting the gym's confirmation. */
    List<BookingResponse> listPendingAssignmentsForGym(Long gymId);

    /** Gym acknowledges a "Random" booking — the coach was already fixed at
     *  booking time (by whichever slot the client picked), this just clears
     *  the pending flag. */
    BookingResponse confirmAssignment(Long bookingId);

    /** Gym manually assigns a pending booking to a different coach — only
     *  valid if that coach has a matching open slot at the same date/time. */
    BookingResponse reassignCoach(Long bookingId, Long newCoachProfileId);

    /** phase_bq — the coach books someone who booked with them directly into
     *  one of their own slots: one seat, no payment, no account. */
    BookingResponse createExternalBooking(Long coachProfileId,
            com.example.fitlink.booking.dto.BookingDtos.CreateExternalBookingRequest request);

    /** phase_bq — corrects an external booking's name or phone; nothing else. */
    BookingResponse updateExternalBooking(Long bookingId, Long coachProfileId,
            com.example.fitlink.booking.dto.BookingDtos.UpdateExternalBookingRequest request);
}
