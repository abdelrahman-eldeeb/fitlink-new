package com.example.fitlink.booking.service;

import com.example.fitlink.booking.dto.BookingDtos.*;
import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.model.SessionNote;
import com.example.fitlink.booking.model.SessionType;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.repository.SessionNoteRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.pkg.service.PackageCancellationService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingRepository           bookingRepository;
    private final AvailabilitySlotRepository  availabilitySlotRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final SessionNoteRepository       sessionNoteRepository;
    private final CoachProfileRepository      coachProfileRepository;
    private final PenaltyService              penaltyService;
    private final ClientPackageService        clientPackageService;
    private final PackageCancellationService  packageCancellationService;
    private final PromoRedemptionService      promoRedemptionService;

    @Override
    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        ClientProfile client = clientProfileRepository.findById(request.clientProfileId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client not found: " + request.clientProfileId()));

        // US-22b — block new bookings while a late-cancellation penalty is unpaid.
        if (penaltyService.hasUnpaidBalance(client.getId())) {
            throw new ConflictException(
                    "You have an unpaid late-cancellation fee. Please pay it off before booking again.");
        }

        AvailabilitySlot slot = availabilitySlotRepository.findById(request.availabilitySlotId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Slot not found: " + request.availabilitySlotId()));

        if (Boolean.TRUE.equals(slot.getIsBooked()))
            throw new ConflictException("This slot is already booked.");

        Long coachId  = slot.getCoach().getId();
        Long clientId = client.getId();

        // ── Rule 1: one session per day per coach ─────────────────────────────
        LocalDateTime dayStart = slot.getSlotDate().atStartOfDay();
        LocalDateTime dayEnd   = dayStart.plusDays(1);
        if (bookingRepository.existsByClientIdAndCoachIdBetween(
                clientId, coachId, dayStart, dayEnd)) {
            throw new ConflictException(
                    "You already have a booking with this coach on " + slot.getSlotDate()
                    + ". Only one session per day is allowed.");
        }

        // ── Rule 2: assessment only for first-time clients ────────────────────
        SessionType sessionType = SessionType.valueOf(request.sessionType());
        if ((sessionType == SessionType.ASSESSMENT_IN_PERSON
                || sessionType == SessionType.ASSESSMENT_ONLINE)
                && bookingRepository.hasCompletedSessionWithCoach(clientId, coachId)) {
            throw new ConflictException(
                    "Assessment sessions are only available for clients who have not yet "
                    + "completed a session with this coach.");
        }

        slot.setIsBooked(true);
        availabilitySlotRepository.save(slot);

        // US-16a — booking-time only validates/reserves package credit; the
        // actual decrement happens at completion time (see completeBooking).
        ClientPackage clientPackage = null;
        if (request.clientPackageId() != null) {
            clientPackage = clientPackageService.requireValidCredit(request.clientPackageId(), isOnline(sessionType));
        }

        boolean useCredit = Boolean.TRUE.equals(request.useCredit());
        if (useCredit) {
            if (clientPackage != null) {
                throw new ConflictException("Cannot pay with My Credit and a package at the same time.");
            }
            if (client.getCreditBalance().compareTo(request.price()) < 0) {
                throw new ConflictException("Insufficient credit.");
            }
        }

        // ── git Booking entity uses field name "slot", not "availabilitySlot" ──
        Booking booking = bookingRepository.save(Booking.builder()
                .client(client)
                .coach(slot.getCoach())
                .availabilitySlot(slot)      // entity field is named availabilitySlot (from entity-fix.zip)
                .sessionType(sessionType)
                .status(BookingStatus.CONFIRMED)
                .scheduledStart(LocalDateTime.of(slot.getSlotDate(), slot.getStartTime()))
                .scheduledEnd(LocalDateTime.of(slot.getSlotDate(), slot.getEndTime()))
                .price(request.price())
                .clientPackage(clientPackage)
                .coachAssignmentPending(Boolean.TRUE.equals(request.randomCoach()))
                .build());

        if (useCredit) {
            client.setCreditBalance(client.getCreditBalance().subtract(request.price()));
            clientProfileRepository.save(client);
        } else if (request.promoCode() != null && !request.promoCode().isBlank() && clientPackage == null) {
            // US-17 — package/credit-paid bookings don't take a promo (no money
            // changes hands at booking time for those; the discount would have
            // nowhere to apply).
            BigDecimal discounted = promoRedemptionService.redeem(request.promoCode(), client.getId(),
                    PromoContextType.BOOKING, booking.getId(), coachId, null, request.price());
            booking.setPrice(discounted);
            booking = bookingRepository.save(booking);
        }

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
    @Transactional(readOnly = true)
    public List<BookingResponse> listPendingAssignmentsForGym(Long gymId) {
        return bookingRepository.findPendingAssignmentByGymId(gymId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public BookingResponse confirmAssignment(Long bookingId) {
        Booking booking = findBooking(bookingId);
        booking.setCoachAssignmentPending(false);
        return toResponse(bookingRepository.save(booking));
    }

    @Override
    @Transactional
    public BookingResponse cancelBooking(Long bookingId) {
        Booking booking = findBooking(bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED)
            throw new ConflictException("Only confirmed bookings can be cancelled.");
        if (booking.getScheduledStart().isBefore(LocalDateTime.now()))
            throw new ConflictException("Cannot cancel a booking that has already started.");
        // US-16b — package-paid bookings go through the coach's return/consume
        // decision instead of Phase 3's automatic penalty charge.
        if (booking.getClientPackage() != null) {
            packageCancellationService.createPendingDecisionIfApplicable(booking);
        } else {
            penaltyService.chargeForLateBookingCancellation(booking);
        }
        booking.setStatus(BookingStatus.CANCELLED);
        bookingRepository.save(booking);
        availabilitySlotRepository.unBookByBookingId(bookingId);
        return toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse completeBooking(Long bookingId, String completedBy) {
        Booking booking = findBooking(bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED)
            throw new ConflictException("Only confirmed bookings can be marked as completed.");
        if ("CLIENT".equals(completedBy) && !isOnline(booking.getSessionType())) {
            throw new ConflictException(
                    "Only the coach can mark an in-person session as completed.");
        }
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedBy(completedBy);
        Booking saved = bookingRepository.save(booking);

        // US-21/US-16a — package credit is decremented at completion, not booking time.
        if (booking.getClientPackage() != null) {
            clientPackageService.consumeSessionIfApplicable(booking.getClientPackage().getId());
        }

        return toResponse(saved);
    }

    private boolean isOnline(SessionType sessionType) {
        return sessionType == SessionType.ONLINE || sessionType == SessionType.ASSESSMENT_ONLINE;
    }

    @Override
    @Transactional
    public SessionNoteResponse saveSessionNote(Long bookingId, Long coachProfileId, SaveSessionNoteRequest request) {
        Booking booking = findBooking(bookingId);
        if (!booking.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This booking does not belong to that coach.");
        }
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw new ConflictException("Notes can only be added to completed sessions.");
        }

        SessionNote note = sessionNoteRepository.findByBookingId(bookingId).orElseGet(() -> {
            CoachProfile coach = coachProfileRepository.findById(coachProfileId)
                    .orElseThrow(() -> new ResourceNotFoundException("Coach not found: " + coachProfileId));
            return SessionNote.builder()
                    .booking(booking)
                    .coach(coach)
                    .client(booking.getClient())
                    .build();
        });
        note.setNoteText(request.noteText());
        return toNoteResponse(sessionNoteRepository.save(note));
    }

    @Override
    @Transactional(readOnly = true)
    public SessionNoteResponse getSessionNote(Long bookingId, Long coachProfileId) {
        SessionNote note = sessionNoteRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("No note for booking: " + bookingId));
        if (!note.getCoach().getId().equals(coachProfileId)) {
            throw new ConflictException("This note does not belong to that coach.");
        }
        return toNoteResponse(note);
    }

    private Booking findBooking(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    private BookingResponse toResponse(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getClient().getId(),
                booking.getClient().getUser().getFullName(),
                booking.getCoach().getId(),
                booking.getSessionType().name(),
                booking.getStatus().name(),
                booking.getScheduledStart(),
                booking.getScheduledEnd(),
                booking.getPrice(),
                booking.getGoogleCalendarEventId(),
                booking.getCompletedBy(),
                booking.getClientPackage() != null ? booking.getClientPackage().getId() : null,
                booking.getCoachAssignmentPending()
        );
    }

    private SessionNoteResponse toNoteResponse(SessionNote note) {
        return new SessionNoteResponse(
                note.getId(),
                note.getBooking().getId(),
                note.getNoteText(),
                note.getCreatedAt(),
                note.getUpdatedAt()
        );
    }
}
