package com.example.fitlink.payment.service;

import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.booking.service.SlotCapacityService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Cash owed for a session or a class, and the decision on whether it arrived.
 *
 * Packages and memberships already had this (phases K and L). Sessions and
 * classes did not: a client could pick "cash", get a confirmed booking, and
 * never pay. Both now start PENDING and only count once the person who took
 * the money says so.
 *
 * Who decides: a coach settles their own sessions, and a gym settles both its
 * classes and the sessions of the coaches affiliated to it — the same split the
 * package flow uses, because the cash physically arrives at the gym desk.
 *
 * Rejecting is not just a flag: the seat has to come back. An unpaid booking
 * that stayed CONFIRMED would hold capacity nobody paid for.
 */
@Service
@RequiredArgsConstructor
public class CashPaymentService {

    private final BookingRepository bookingRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final SlotCapacityService slotCapacityService;
    private final NotificationService notificationService;
    private final PenaltyService penaltyService;

    // ── listing ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PendingCashPaymentResponse> listPendingSessionsForCoach(Long coachProfileId) {
        return bookingRepository.findPendingPaymentByCoachId(coachProfileId)
                .stream().map(CashPaymentService::toSessionResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PendingCashPaymentResponse> listPendingSessionsForGym(Long gymId) {
        return bookingRepository.findPendingPaymentByGymId(gymId)
                .stream().map(CashPaymentService::toSessionResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PendingCashPaymentResponse> listPendingClassesForGym(Long gymId) {
        return classRegistrationRepository.findPendingPaymentByGymId(gymId)
                .stream().map(CashPaymentService::toClassResponse).toList();
    }

    // ── session decisions ────────────────────────────────────────────────────

    @Transactional
    public PendingCashPaymentResponse confirmSession(Long bookingId) {
        Booking b = requirePendingBooking(bookingId);
        b.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        bookingRepository.save(b);
        notificationService.notify(b.getClient().getUser().getId(), "Payment confirmed",
                "Your cash payment for the session on "
                        + b.getAvailabilitySlot().getSlotDate() + " was confirmed.");
        return toSessionResponse(b);
    }

    @Transactional
    public PendingCashPaymentResponse rejectSession(Long bookingId) {
        Booking b = requirePendingBooking(bookingId);
        b.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
        // The seat goes back: money never came, so the booking never stood.
        b.setStatus(BookingStatus.CANCELLED);
        bookingRepository.save(b);
        bookingRepository.flush();
        slotCapacityService.refreshFullFlag(b.getAvailabilitySlot());

        // The slot was held and the coach's time was blocked out, so the debt
        // doesn't disappear with the booking — the client is charged the full
        // amount they never handed over, and the coach is made whole.
        penaltyService.chargeForUnpaidCashSession(b);

        notificationService.notify(b.getClient().getUser().getId(), "Session cancelled",
                "Your cash payment for the session on " + b.getAvailabilitySlot().getSlotDate()
                        + " wasn't confirmed, so the booking was cancelled.");
        return toSessionResponse(b);
    }

    // ── class decisions ──────────────────────────────────────────────────────

    @Transactional
    public PendingCashPaymentResponse confirmClass(Long registrationId) {
        ClassRegistration r = requirePendingRegistration(registrationId);
        r.setPaymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED);
        classRegistrationRepository.save(r);
        notificationService.notify(r.getClient().getUser().getId(), "Payment confirmed",
                "Your cash payment for \"" + r.getClassSchedule().getClassName()
                        + "\" was confirmed.");
        return toClassResponse(r);
    }

    @Transactional
    public PendingCashPaymentResponse rejectClass(Long registrationId) {
        ClassRegistration r = requirePendingRegistration(registrationId);
        r.setPaymentConfirmationStatus(PaymentConfirmationStatus.REJECTED);
        r.setStatus(RegistrationStatus.CANCELLED);
        classRegistrationRepository.save(r);

        // Hand the place back to the class, the same way a cancellation does.
        ClassSchedule schedule = r.getClassSchedule();
        schedule.setAvailableSlots(
                Math.min(schedule.getTotalSlots(), schedule.getAvailableSlots() + 1));
        classScheduleRepository.save(schedule);

        // Same as a session: the place was held on the promise of cash, so the
        // unpaid amount is charged in full and credited to the gym.
        penaltyService.chargeForUnpaidCashClass(r);

        notificationService.notify(r.getClient().getUser().getId(), "Registration cancelled",
                "Your cash payment for \"" + schedule.getClassName()
                        + "\" wasn't confirmed, so your place was released.");
        return toClassResponse(r);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Both decisions are one-shot — a settled payment can't be flipped later. */
    private Booking requirePendingBooking(Long bookingId) {
        Booking b = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (b.getPaymentConfirmationStatus() != PaymentConfirmationStatus.PENDING) {
            throw new ConflictException("This payment has already been settled.");
        }
        return b;
    }

    private ClassRegistration requirePendingRegistration(Long registrationId) {
        ClassRegistration r = classRegistrationRepository.findById(registrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + registrationId));
        if (r.getPaymentConfirmationStatus() != PaymentConfirmationStatus.PENDING) {
            throw new ConflictException("This payment has already been settled.");
        }
        return r;
    }

    private static PendingCashPaymentResponse toSessionResponse(Booking b) {
        return new PendingCashPaymentResponse(
                "SESSION",
                b.getId(),
                b.getClient().getUser().getFullName(),
                "Session with " + b.getAvailabilitySlot().getCoach().getUser().getFullName(),
                b.getAvailabilitySlot().getSlotDate().toString(),
                b.getAvailabilitySlot().getStartTime().toString(),
                b.getPrice() == null ? BigDecimal.ZERO : b.getPrice(),
                b.getPaymentConfirmationStatus().name());
    }

    private static PendingCashPaymentResponse toClassResponse(ClassRegistration r) {
        ClassSchedule s = r.getClassSchedule();
        return new PendingCashPaymentResponse(
                "CLASS",
                r.getId(),
                r.getClient().getUser().getFullName(),
                s.getClassName(),
                s.getClassDate().toString(),
                s.getStartTime().toString(),
                s.getPriceEgp() == null ? BigDecimal.ZERO : s.getPriceEgp(),
                r.getPaymentConfirmationStatus().name());
    }
}
