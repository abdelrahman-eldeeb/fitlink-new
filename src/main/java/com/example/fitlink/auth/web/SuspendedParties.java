package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.repository.AccessLinkRepository;
import com.example.fitlink.auth.repository.SuspendedPartyRepository;
import com.example.fitlink.common.exception.UnavailableAccountException;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.CoachProfileRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;
import java.util.Map;

/**
 * Nobody does anything with a suspended account (owner rule 2026-09-19,
 * interactions) — not only find it, which Discoverability already refused.
 *
 * <p>Every write that names a record — in its path or its body — is checked
 * against the people that record concerns: a booking's client and coach, a
 * class's gym, an inquiry's coach and client, a waitlist place's client and
 * whoever it waits on. If any of them is suspended, and it is not the caller,
 * the write is refused as not found, naming the kind of account
 * ({@link UnavailableAccountException}). Both directions: a client acting on a
 * suspended coach or gym, and a coach or gym acting on a suspended client.
 *
 * <p>Keyed on the variable's <em>name</em>, like OwnershipGuard, so a new
 * endpoint that uses one of these ids is covered the day it is written. Reads
 * are left alone here: history with a suspended account still loads, and the
 * account's own pages are Discoverability's.
 *
 * <p>Who still gets through:
 * <ul>
 *   <li>admin, always;</li>
 *   <li>the suspended account itself (in practice nobody — its sessions are
 *       refused at sign-in);</li>
 *   <li>a gym acting on a suspended coach it employs — its own roster;</li>
 *   <li>the routes in {@link #EXEMPT}: the ways out of an existing
 *       relationship that protect somebody's money or record what already
 *       happened, and the pass for a package or membership already held.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class SuspendedParties {

    /** How much of the check an exempt route skips. */
    enum Exemption {
        /** All of it: the route only settles or ends what already exists. */
        EXIT,
        /** The record in the path, which the gym is moving off a suspended coach;
         *  the coach it is moved <em>to</em>, named in the body, is still checked. */
        ROSTER
    }

    /**
     * The explicit exceptions, by route. Everything not listed is checked —
     * an allowlist of ways out, not a list of things to block.
     */
    static final Map<String, Exemption> EXEMPT = Map.ofEntries(
            // Cancelling and disputing: the client gets their money back from
            // a suspended coach or gym, and a coach can still hand back a
            // suspended client's session. Protecting the money beats blocking.
            Map.entry("PATCH /api/bookings/{bookingId}/cancel", Exemption.EXIT),
            Map.entry("PATCH /api/bookings/{bookingId}/coach-cancel", Exemption.EXIT),
            Map.entry("DELETE /api/classes/{classScheduleId}/registrations/{clientProfileId}", Exemption.EXIT),
            Map.entry("POST /api/disputes", Exemption.EXIT),
            Map.entry("POST /api/class-registrations/{classRegId}/dispute", Exemption.EXIT),
            Map.entry("POST /api/client-packages/{clientPackageId}/dispute", Exemption.EXIT),
            Map.entry("POST /api/client-memberships/{clientMembershipId}/dispute", Exemption.EXIT),
            // Settling what already happened: cash handed over at the desk,
            // a session run, a class attended.
            Map.entry("PATCH /api/bookings/{bookingId}/complete", Exemption.EXIT),
            Map.entry("PATCH /api/bookings/{bookingId}/payment/confirm", Exemption.EXIT),
            Map.entry("PATCH /api/bookings/{bookingId}/payment/reject", Exemption.EXIT),
            Map.entry("PATCH /api/class-registrations/{registrationId}/payment/confirm", Exemption.EXIT),
            Map.entry("PATCH /api/class-registrations/{registrationId}/payment/reject", Exemption.EXIT),
            Map.entry("PATCH /api/client-packages/{clientPackageId}/payment/confirm", Exemption.EXIT),
            Map.entry("PATCH /api/client-packages/{clientPackageId}/payment/reject", Exemption.EXIT),
            Map.entry("PATCH /api/client-memberships/{clientMembershipId}/payment/confirm", Exemption.EXIT),
            Map.entry("PATCH /api/client-memberships/{clientMembershipId}/payment/reject", Exemption.EXIT),
            Map.entry("PATCH /api/classes/{classScheduleId}/registrations/{clientProfileId}/attend", Exemption.EXIT),
            // Walking away: leaving a queue, withdrawing a request, saying no.
            Map.entry("DELETE /api/waitlist/{entryId}", Exemption.EXIT),
            Map.entry("PATCH /api/reschedule-requests/{requestId}/reject", Exemption.EXIT),
            Map.entry("PATCH /api/coaches/{coachProfileId}/diet/requests/{requestId}/decline", Exemption.EXIT),
            Map.entry("PATCH /api/coaches/{coachProfileId}/grocery/requests/{requestId}/decline", Exemption.EXIT),
            Map.entry("DELETE /api/clients/{clientProfileId}/diet/requests/{requestId}", Exemption.EXIT),
            Map.entry("DELETE /api/clients/{clientProfileId}/grocery/requests/{requestId}", Exemption.EXIT),
            Map.entry("DELETE /api/clients/{clientProfileId}/workout-plan-requests/{requestId}", Exemption.EXIT),
            // The caller's own record, which reaches nobody: a client's
            // workout log, the calendar entry on their own phone.
            Map.entry("PUT /api/clients/{clientProfileId}/bookings/{bookingId}/workout-log", Exemption.EXIT),
            Map.entry("PATCH /api/bookings/{bookingId}/calendar-event", Exemption.EXIT),
            // Showing the pass for a package or membership the client already
            // holds: what was bought before the suspension carries on (owner
            // decision 2026-09-19). Only the holder's own and still-live one —
            // OwnershipGuard and QrHolderController check both — and nothing
            // new is sold: the purchase routes stay checked.
            Map.entry("POST /api/users/{userId}/packages/{clientPackageId}/pass", Exemption.EXIT),
            Map.entry("POST /api/users/{userId}/memberships/{membershipId}/entry-pass", Exemption.EXIT),
            // A gym moving a suspended coach's work to someone else.
            Map.entry("PATCH /api/bookings/{bookingId}/reassign-coach", Exemption.ROSTER),
            Map.entry("PATCH /api/client-packages/{clientPackageId}/assign-coach", Exemption.ROSTER));

    private final SuspendedPartyRepository parties;
    private final AccessLinkRepository accessLinkRepository;
    private final CoachProfileRepository coachProfileRepository;

    /** The exemption for this request's route, or null. */
    static Exemption exemption(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? null : EXEMPT.get(request.getMethod().toUpperCase() + " " + pattern);
    }

    /**
     * The suspended people behind one id, or an empty list when there are
     * none — or when the name is not one this rule knows, which is every
     * caller's own record (templates, plans, areas) and admin's.
     *
     * @param path the request path, for the one name used by four records
     */
    @Transactional(readOnly = true)
    public List<User> behind(String name, long id, String path) {
        return switch (name) {
            case "coachProfileId" -> parties.coach(id);
            case "gymId" -> parties.gym(id);
            case "clientProfileId" -> parties.client(id);
            case "bookingId" -> parties.booking(id);
            case "classRegistrationId", "registrationId", "classRegId" -> parties.classRegistration(id);
            case "clientPackageId" -> parties.clientPackage(id);
            case "clientMembershipId", "membershipId" -> parties.clientMembership(id);
            case "classScheduleId" -> parties.classSchedule(id);
            case "slotId", "availabilitySlotId" -> parties.availabilitySlot(id);
            case "packageId", "coachPackageId" -> parties.coachPackage(id);
            case "membershipTierId" -> parties.membershipTier(id);
            case "positionId" -> parties.gymPosition(id);
            case "applicationId" -> parties.application(id);
            case "invitationId" -> parties.invitation(id);
            case "inquiryId" -> parties.inquiry(id);
            case "healthMetricId" -> parties.healthMetric(id);
            case "entryId" -> path.startsWith("/api/waitlist/") ? parties.waitlistEntry(id) : List.of();
            case "perkId" -> path.startsWith("/api/loyalty-perks/") ? parties.loyaltyPerk(id) : List.of();
            case "requestId" -> {
                if (path.contains("/reschedule-requests/")) yield parties.rescheduleRequest(id);
                if (path.contains("/diet/requests/")) yield parties.dietPlanRequest(id);
                if (path.contains("/grocery/requests/")) yield parties.groceryListRequest(id);
                if (path.contains("/workout-plan-requests/")) yield parties.workoutPlanRequest(id);
                yield List.of();
            }
            default -> List.of();
        };
    }

    /** Refuses unless every suspended party is the caller, or a coach the caller's gym employs. */
    public void requireNone(List<User> suspended) {
        if (suspended.isEmpty()) return;
        AuthenticatedUser me = caller();
        if (me != null && me.isAdmin()) return;
        for (User party : suspended) {
            if (me != null && party.getId().equals(me.userId())) continue;
            if (me != null && employs(me, party)) continue;
            throw UnavailableAccountException.of(party.getRole());
        }
    }

    public void check(String name, long id, String path) {
        requireNone(behind(name, id, path));
    }

    private boolean employs(AuthenticatedUser me, User party) {
        if (me.role() != UserRole.GYM_MANAGER || party.getRole() != UserRole.COACH) return false;
        return coachProfileRepository.findByUserId(party.getId())
                .map(coach -> accessLinkRepository.coachAffiliatedWithManager(coach.getId(), me.userId()) > 0)
                .orElse(false);
    }

    static AuthenticatedUser caller() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser me ? me : null;
    }
}
