package com.example.fitlink.schedule.controller;

import jakarta.validation.Valid;
import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.schedule.dto.ScheduleDtos.*;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.service.ClassRegistrationService;
import com.example.fitlink.schedule.service.ClassScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class ClassScheduleController {

    private final ClassScheduleService classScheduleService;
    private final ClassRegistrationService classRegistrationService;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final SessionOwnership sessionOwnership;
    private final com.example.fitlink.auth.web.ClientContact clientContact;

    @PostMapping("/api/gyms/{gymId}/classes")
    public ResponseEntity<ClassScheduleResponse> createClass(
            @PathVariable Long gymId,
            @Valid @RequestBody CreateClassScheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(classScheduleService.createClass(gymId, request));
    }

    @GetMapping("/api/gyms/{gymId}/classes")
    public ResponseEntity<List<ClassScheduleResponse>> listUpcoming(
            @PathVariable Long gymId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate) {
        return ResponseEntity.ok(
                classScheduleService.listUpcomingForGym(gymId, fromDate != null ? fromDate : LocalDate.now()));
    }

    /**
     * Browse feed: what is on across every gym, soonest first.
     *
     * Mapped on the collection rather than /api/classes/upcoming — this app
     * routes that to /api/classes/{classScheduleId} and then fails trying to
     * parse "upcoming" as a Long.
     */
    @GetMapping("/api/classes")
    public ResponseEntity<List<ClassScheduleResponse>> listUpcomingAcrossGyms(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(classScheduleService.listUpcomingAcrossGyms(
                fromDate != null ? fromDate : LocalDate.now(), limit));
    }

    @GetMapping("/api/classes/{classScheduleId}")
    public ResponseEntity<ClassScheduleResponse> getById(@PathVariable Long classScheduleId) {
        return ResponseEntity.ok(classScheduleService.getById(classScheduleId));
    }

    /**
     * The class in the path is deliberately unguarded — a client who has never
     * touched it is exactly who registers, so there is no relationship for
     * OwnershipGuard to check. That left the body's {@code clientProfileId}
     * as the only say in who gets registered, and the guard never reads a
     * body: any signed-in client could register a stranger for a class and,
     * on a card or credit method, charge them for it. The id is now verified
     * against the session before it reaches the service.
     */
    @PostMapping("/api/classes/{classScheduleId}/registrations")
    public ResponseEntity<Void> register(
            @PathVariable Long classScheduleId,
            @Valid @RequestBody RegisterForClassRequest request) {
        Long clientProfileId = sessionOwnership.requireOwnClientProfile(request.clientProfileId());
        classRegistrationService.register(classScheduleId, clientProfileId,
                request.promoCode(), request.paymentMethod(), request.clientMembershipId());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/api/classes/{classScheduleId}/registrations/{clientProfileId}")
    public ResponseEntity<Void> cancel(
            @PathVariable Long classScheduleId,
            @PathVariable Long clientProfileId) {
        classRegistrationService.cancel(classScheduleId, clientProfileId);
        return ResponseEntity.noContent().build();
    }

    /**
     * "Mark as completed" for one place: ATTENDED -> COMPLETED (owner,
     * 2026-09-24, the session rule). The class's coach; the gym only for a
     * class with no coach. A client never completes a place — rating a class
     * waits for the coach. Admin uses Admin -> Bookings. The path keeps its
     * old name so existing links and the call surface still match.
     */
    @PatchMapping("/api/classes/{classScheduleId}/registrations/{clientProfileId}/attend")
    public ResponseEntity<Void> markAttended(
            @PathVariable Long classScheduleId,
            @PathVariable Long clientProfileId) {
        var me = sessionOwnership.current();
        if (me.role() == com.example.fitlink.user.model.UserRole.COACH) {
            classRegistrationService.completeAsCoach(classScheduleId, clientProfileId, me.userId());
        } else if (me.role() == com.example.fitlink.user.model.UserRole.GYM_MANAGER) {
            classRegistrationService.completeAsGym(classScheduleId, clientProfileId);
        } else {
            throw new com.example.fitlink.common.exception.ConflictException(
                    "Only the class's coach marks a place completed.");
        }
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/classes/{classScheduleId}/slots")
    public ResponseEntity<ClassScheduleResponse> updateSlots(
            @PathVariable Long classScheduleId,
            @RequestParam int totalSlots) {
        return ResponseEntity.ok(classScheduleService.updateTotalSlots(classScheduleId, totalSlots));
    }

    /** US-62a — gym deactivates a class; registrations cancelled/refunded. */
    /** Classes this gym has already run. */
    @GetMapping("/api/gyms/{gymId}/classes/completed")
    public ResponseEntity<List<ClassScheduleResponse>> listCompleted(@PathVariable Long gymId) {
        return ResponseEntity.ok(classScheduleService.listCompletedForGym(gymId));
    }

    /** Assign, reassign or (with a null coachProfileId) unassign a class's coach. */
    @PatchMapping("/api/gyms/{gymId}/classes/{classScheduleId}/assign-coach")
    public ResponseEntity<ClassScheduleResponse> assignCoach(
            @PathVariable Long gymId, @PathVariable Long classScheduleId,
            @Valid @RequestBody AssignClassCoachRequest request) {
        return ResponseEntity.ok(
                classScheduleService.assignCoach(gymId, classScheduleId, request.coachProfileId()));
    }

    @PatchMapping("/api/gyms/{gymId}/classes/{classScheduleId}/deactivate")
    public ResponseEntity<ClassScheduleResponse> deactivate(
            @PathVariable Long gymId, @PathVariable Long classScheduleId) {
        return ResponseEntity.ok(classScheduleService.deactivate(classScheduleId, gymId));
    }

    /** Gym-side "mark as completed" for a class with no coach: completes every
     *  place whose QR was scanned. A class with a coach is the coach's. */
    @PatchMapping("/api/gyms/{gymId}/classes/{classScheduleId}/complete")
    public ResponseEntity<Void> markCompleted(
            @PathVariable Long gymId, @PathVariable Long classScheduleId) {
        classRegistrationService.completeAllAttendedForClass(classScheduleId, gymId);
        return ResponseEntity.noContent().build();
    }

    /**
     * External attendees (phase_bq): people who booked the class with the gym
     * directly, entered by name and phone to hold a place. They come back on
     * the roster below, marked EXTERNAL. The gym's alone — {@code gymId} is
     * pinned to the caller by OwnershipGuard, RolePolicy's {@code /api/gyms/**}
     * is GYM, and the service checks the class and place belong to that gym.
     */
    @PostMapping("/api/gyms/{gymId}/classes/{classScheduleId}/external-registrations")
    public ResponseEntity<java.util.Map<String, Long>> addExternalAttendee(
            @PathVariable Long gymId, @PathVariable Long classScheduleId,
            @Valid @RequestBody com.example.fitlink.schedule.dto.ScheduleDtos.ExternalAttendeeRequest request) {
        Long id = classRegistrationService.addExternalAttendee(
                gymId, classScheduleId, request.clientName(), request.clientPhone());
        return ResponseEntity.status(HttpStatus.CREATED).body(java.util.Map.of("registrationId", id));
    }

    @PatchMapping("/api/gyms/{gymId}/classes/{classScheduleId}/external-registrations/{registrationId}")
    public ResponseEntity<Void> updateExternalAttendee(
            @PathVariable Long gymId, @PathVariable Long classScheduleId, @PathVariable Long registrationId,
            @Valid @RequestBody com.example.fitlink.schedule.dto.ScheduleDtos.ExternalAttendeeRequest request) {
        classRegistrationService.updateExternalAttendee(
                gymId, classScheduleId, registrationId, request.clientName(), request.clientPhone());
        return ResponseEntity.noContent().build();
    }

    /** No window, no fee, no refund: the place goes back to the class. */
    @PatchMapping("/api/gyms/{gymId}/classes/{classScheduleId}/external-registrations/{registrationId}/cancel")
    public ResponseEntity<Void> cancelExternalAttendee(
            @PathVariable Long gymId, @PathVariable Long classScheduleId, @PathVariable Long registrationId) {
        classRegistrationService.cancelExternalAttendee(gymId, classScheduleId, registrationId);
        return ResponseEntity.noContent().build();
    }

    /** Roster for a gym: who's registered for one of its classes. */
    @GetMapping("/api/classes/{classScheduleId}/registrations")
    @Transactional(readOnly = true)
    public ResponseEntity<List<ClassRegistrantResponse>> listRegistrants(@PathVariable Long classScheduleId) {
        var all = classRegistrationRepository.findByClassScheduleId(classScheduleId);
        // A client who cancelled and took the class again has a row per place
        // (phase_ba): the roster shows their latest, not the ones given up.
        // External attendees (phase_bq) have no client to repeat, so each row
        // stands on its own.
        var latest = new java.util.HashMap<Long, Long>();
        all.stream().filter(r -> !r.isExternal())
                .forEach(r -> latest.merge(r.getClient().getId(), r.getId(), Math::max));
        // Cancelled and no-show places are the admin's to see (owner,
        // 2026-09-24), and a FULL row was never a place.
        var registrations = all.stream()
                .filter(r -> r.isExternal() || r.getId().equals(latest.get(r.getClient().getId())))
                .filter(r -> r.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.REGISTERED
                        || r.getStatus() == com.example.fitlink.schedule.model.RegistrationStatus.COMPLETED)
                .toList();
        var now = java.time.LocalDateTime.now();
        // A place still on shows the phone; only an attended one opens the
        // client's profile to the gym (owner, 2026-09-18). The coach teaching
        // the class reaches a place still on as well, to read and only until
        // the class ends (owner, 2026-09-19).
        var reachable = clientContact.reachable(
                registrations.stream().filter(r -> !r.isExternal()).map(r -> r.getClient().getId()).toList());
        List<ClassRegistrantResponse> result = registrations.stream()
                        .map(r -> new ClassRegistrantResponse(
                                r.getId(),
                                r.isExternal() ? null : r.getClient().getId(),
                                r.holderName(),
                                clientContact.phoneOnClassPlace(r),
                                String.valueOf(r.getStatus()),
                                !r.isExternal() && reachable.contains(r.getClient().getId()),
                                com.example.fitlink.booking.model.BookingLifecycleStatus.of(r, now).name(),
                                r.getAttendedAt(),
                                r.getBookingSource().name(),
                                r.getBookingSource().clientType()
                        ))
                        .toList();
        return ResponseEntity.ok(result);
    }

    /**
     * All class registrations for a client — same idea as listForClient on bookings.
     * Returns every registration (past and upcoming) so MyBookings can display them
     * alongside 1-on-1 session bookings with the same card structure.
     */
    /** US-57d — the coach's own "My Classes" list. Assignment is immediate, so
     *  everything here is a class they are down to run; there is no accept or
     *  reject step and no endpoint for one. */
    @GetMapping("/api/coaches/{coachProfileId}/classes")
    public ResponseEntity<List<ClassScheduleResponse>> listForCoach(@PathVariable Long coachProfileId) {
        return ResponseEntity.ok(classScheduleService.listForCoach(coachProfileId));
    }

    @GetMapping("/api/clients/{clientProfileId}/class-registrations")
    @Transactional(readOnly = true)
    public ResponseEntity<List<ClientClassRegistrationResponse>> getClientRegistrations(
            @PathVariable Long clientProfileId) {

        List<ClientClassRegistrationResponse> result =
                // Live and completed places only (owner, 2026-09-24).
                classRegistrationRepository.findVisibleByClientId(clientProfileId).stream()
                        .map(r -> new ClientClassRegistrationResponse(
                                r.getId(),
                                r.getClassSchedule().getId(),
                                r.getClassSchedule().getClassName(),
                                r.getClassSchedule().getClassDate().toString(),
                                r.getClassSchedule().getStartTime().toString().substring(0, 5),
                                r.getClassSchedule().getEndTime().toString().substring(0, 5),
                                r.getClassSchedule().getGym().getBusinessName(),
                                String.valueOf(r.getStatus()),  // works for String or enum
                                r.getClassSchedule().getCoachProfile() == null ? null
                                        : r.getClassSchedule().getCoachProfile().getId(),
                                r.getClassSchedule().getCoachProfile() == null ? null
                                        : r.getClassSchedule().getCoachProfile().getUser().getFullName(),
                                r.getClassSchedule().getGym().getId(),
                                r.getPaymentConfirmationStatus().name(),
                                com.example.fitlink.booking.model.BookingLifecycleStatus.of(r).name(),
                                r.getAttendedAt()
                        ))
                        .toList();

        return ResponseEntity.ok(result);
    }
}
