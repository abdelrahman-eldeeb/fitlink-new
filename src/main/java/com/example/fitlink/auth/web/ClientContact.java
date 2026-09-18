package com.example.fitlink.auth.web;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.user.model.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Set;

/**
 * What a provider's list row may say about the client on it (owner,
 * 2026-09-18): the phone number of someone they are about to see, and whether
 * the client's profile will open for them.
 *
 * <p>The two are deliberately different rules. The profile, health notes and
 * progress open only once there is a real relationship —
 * {@link OwnershipGuard#reachableClients}. The phone is narrower in scope and
 * wider in time: it belongs to one booking or class place, shows while that is
 * still on or already done, and goes when it is cancelled. That lets a coach
 * call the client before a first session without opening their record.
 *
 * <p>Both answers depend on who is asking, so they come from the session, and
 * with no signed-in caller (a scheduler building the same response) they are
 * simply absent.
 */
@Component
@RequiredArgsConstructor
public class ClientContact {

    private final OwnershipGuard ownershipGuard;

    /** Which of these clients the caller's profile links may lead to. Empty
     *  with no caller. One set of queries for the whole page. */
    public Set<Long> reachable(Collection<Long> clientProfileIds) {
        AuthenticatedUser me = viewer();
        return me == null ? Set.of() : ownershipGuard.reachableClients(me, clientProfileIds);
    }

    /**
     * The client's phone on a booking, for that booking's coach or the gym the
     * coach works for, while the booking is CONFIRMED or COMPLETED. Null for a
     * cancelled booking, for anybody else, and for the client themselves —
     * it is their own number.
     */
    public String phoneOnBooking(Booking booking) {
        if (booking.getStatus() == BookingStatus.CANCELLED) return null;
        AuthenticatedUser me = viewer();
        if (me == null) return null;
        var coach = booking.getCoach();
        boolean party = me.isAdmin()
                || (me.role() == UserRole.COACH && coach.getUser().getId().equals(me.userId()))
                || (me.role() == UserRole.GYM_MANAGER && coach.getAffiliatedGym() != null
                        && coach.getAffiliatedGym().getManager().getId().equals(me.userId()));
        return party ? booking.getClient().getUser().getPhoneNumber() : null;
    }

    /**
     * The client's phone on a class roster row — the roster is already the
     * class staff's alone (OwnershipGuard) — while the place is still on or
     * was attended. A cancelled place shows no number.
     */
    public String phoneOnClassPlace(ClassRegistration registration) {
        RegistrationStatus status = registration.getStatus();
        return status == RegistrationStatus.REGISTERED || status == RegistrationStatus.ATTENDED
                ? registration.getClient().getUser().getPhoneNumber()
                : null;
    }

    private static AuthenticatedUser viewer() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser me ? me : null;
    }
}
