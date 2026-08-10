package com.example.fitlink.schedule.service;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.schedule.model.ClassPaymentMethod;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.loyalty.service.LoyaltyPointsService;
import com.example.fitlink.penalty.service.PenaltyService;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * US-08 - the real-time slot counter logic. register() and cancel() are
 * mirror images of each other: one decrements availableSlots and marks a
 * row REGISTERED, the other increments it back and flips the row to
 * CANCELLED. Both are @Transactional because they touch two tables
 * (ClassSchedule's counter AND ClassRegistration's row) that must stay in
 * sync - if one save failed, we'd end up with a wrong slot count.
 *
 * There is at most ONE ClassRegistration row per (class, client) pair -
 * enforced by a DB unique constraint - so every path below looks up any
 * existing row first and reuses it instead of inserting a fresh one,
 * rather than ever having two rows for the same client/class.
 */
@Service
@RequiredArgsConstructor
public class ClassRegistrationServiceImpl implements ClassRegistrationService {

    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final BookingRepository bookingRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final PenaltyService penaltyService;
    private final PromoRedemptionService promoRedemptionService;
    private final LoyaltyPointsService loyaltyPointsService;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public void register(Long classScheduleId, Long clientProfileId, String promoCode,
                         String paymentMethod) {
        ClassPaymentMethod method = "CASH".equalsIgnoreCase(paymentMethod)
                ? ClassPaymentMethod.CASH : ClassPaymentMethod.VISA;
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client profile not found: " + clientProfileId));

        // US-22b — block new registrations while a late-cancellation penalty is unpaid.
        if (penaltyService.hasUnpaidBalance(clientProfileId)) {
            throw new ConflictException(
                    "You have an unpaid late-cancellation fee. Please pay it off before registering again.");
        }

        Optional<ClassRegistration> existing = classRegistrationRepository
                .findByClassScheduleIdAndClientId(classScheduleId, clientProfileId);

        // Only an ACTIVE registration blocks a second attempt - a client
        // with a CANCELLED or FULL row from before is free to try again.
        if (existing.filter(r -> r.getStatus() == RegistrationStatus.REGISTERED).isPresent()) {
            throw new ConflictException("Client is already registered for this class.");
        }

        // Can't overlap a 1-on-1 session or another class already registered for.
        java.time.LocalDateTime classStart = classSchedule.getClassDate().atTime(classSchedule.getStartTime());
        java.time.LocalDateTime classEnd = classSchedule.getClassDate().atTime(classSchedule.getEndTime());
        if (bookingRepository.existsOverlappingForClient(clientProfileId, classStart, classEnd)
                || classRegistrationRepository.existsOverlappingForClient(clientProfileId,
                        classSchedule.getClassDate(), classSchedule.getStartTime(), classSchedule.getEndTime())) {
            throw new ConflictException("You already have a session or class at this time.");
        }

        if (classSchedule.getAvailableSlots() <= 0) {
            // Record the failed attempt as FULL instead of just throwing
            // with nothing persisted - reuse the existing row for this
            // client+class pair if one exists (the unique constraint only
            // allows one), otherwise create it fresh.
            ClassRegistration attempt = existing.orElseGet(() -> ClassRegistration.builder()
                    .classSchedule(classSchedule)
                    .client(client)
                    .build());
            attempt.setStatus(RegistrationStatus.FULL);
            classRegistrationRepository.save(attempt);

            throw new ConflictException("This class is fully booked.");
        }

        // The actual "real-time availability" the client app reads - this
        // number reaching 0 is what makes the class show as full everywhere.
        classSchedule.setAvailableSlots(classSchedule.getAvailableSlots() - 1);
        classScheduleRepository.save(classSchedule);

        ClassRegistration registration = existing.orElseGet(() -> ClassRegistration.builder()
                .classSchedule(classSchedule)
                .client(client)
                .build());
        registration.setStatus(RegistrationStatus.REGISTERED);
        registration.setPaymentMethod(method);
        // Cash is only money once the gym says it arrived; card settles at once.
        registration.setPaymentConfirmationStatus(method == ClassPaymentMethod.CASH
                ? PaymentConfirmationStatus.PENDING
                : PaymentConfirmationStatus.CONFIRMED);
        registration = classRegistrationRepository.save(registration);

        // US-17 — analytics/audit only; the class price itself isn't adjusted anywhere
        // (there's no Payment record for classes today), so this just records the discount.
        if (promoCode != null && !promoCode.isBlank() && classSchedule.getPriceEgp() != null) {
            promoRedemptionService.redeem(promoCode, clientProfileId, PromoContextType.CLASS,
                    registration.getId(), null, classSchedule.getGym().getId(), classSchedule.getPriceEgp());
        }
    }

    @Override
    @Transactional
    public void cancel(Long classScheduleId, Long clientProfileId) {
        ClassRegistration registration = classRegistrationRepository
                .findByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));

        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new ConflictException("Registration is not in a cancellable state.");
        }

        penaltyService.chargeForLateClassCancellation(registration);

        // Mark cancelled rather than deleting - keeps a record that this
        // client WAS registered and backed out, useful for attendance/
        // no-show tracking later.
        registration.setStatus(RegistrationStatus.CANCELLED);
        classRegistrationRepository.save(registration);

        // Give the slot back so another client can take it.
        ClassSchedule classSchedule = registration.getClassSchedule();
        classSchedule.setAvailableSlots(classSchedule.getAvailableSlots() + 1);
        classScheduleRepository.save(classSchedule);

        // US-43b — let anyone waiting for this class know a spot opened up.
        eventPublisher.publishEvent(new com.example.fitlink.schedule.event.ClassSpotFreedEvent(classSchedule.getId()));
    }

    @Override
    @Transactional
    public void markAttended(Long classScheduleId, Long clientProfileId) {
        ClassRegistration registration = classRegistrationRepository
                .findByClassScheduleIdAndClientId(classScheduleId, clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Registration not found."));

        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new ConflictException("Only a registered class can be marked attended.");
        }
        registration.setStatus(RegistrationStatus.ATTENDED);
        classRegistrationRepository.save(registration);

        // US-48 — attending a class earns loyalty points, but only when the
        // place was actually paid for. Unpaid cash is penalised, not rewarded.
        if (registration.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED) {
            loyaltyPointsService.awardForAttendedClass(registration.getClient().getId());
        }
    }

    @Override
    @Transactional
    public void markAllAttendedForClass(Long classScheduleId, Long gymId) {
        ClassSchedule classSchedule = classScheduleRepository.findById(classScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Class schedule not found: " + classScheduleId));
        if (!classSchedule.getGym().getId().equals(gymId)) {
            throw new ConflictException("This class doesn't belong to this gym.");
        }
        for (ClassRegistration registration : classRegistrationRepository.findByClassScheduleId(classScheduleId)) {
            if (registration.getStatus() == RegistrationStatus.REGISTERED) {
                markAttended(classScheduleId, registration.getClient().getId());
            }
        }
    }
}
