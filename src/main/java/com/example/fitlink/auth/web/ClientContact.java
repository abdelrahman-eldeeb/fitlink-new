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
     * Whether the caller may open this client's record but not write to it —
     * a coach whose only tie is a class they teach, or a prospect they are
     * reading (owner, 2026-09-19). The profile screen hides its write actions
     * on it; the guard refuses them regardless. False with no caller.
     */
    public boolean readOnly(Long clientProfileId) {
        AuthenticatedUser me = viewer();
        return me != null && !ownershipGuard.mayWriteClient(me, clientProfileId);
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
        if (!party) return null;
        // The number the coach typed: an external booking has no account.
        return booking.isExternal() ? booking.getExternalClientPhone()
                : booking.getClient().getUser().getPhoneNumber();
    }

    /**
     * The client's phone on a class roster row — the roster is already the
     * class staff's alone (OwnershipGuard) — while the place is still on or
     * was attended. A cancelled place shows no number.
     *
     * <p>The teaching coach sees it only until the class ends, the same window
     * the class gives them on the client's record (owner, 2026-09-19): past
     * that, the class is no tie of theirs. The gym keeps it — the roster is
     * the gym's record of who came.
     */
    public String phoneOnClassPlace(ClassRegistration registration) {
        RegistrationStatus status = registration.getStatus();
        if (status != RegistrationStatus.REGISTERED && status != RegistrationStatus.COMPLETED) return null;
        AuthenticatedUser me = viewer();
        if (me != null && me.role() == UserRole.COACH && hasEnded(registration.getClassSchedule())) return null;
        return registration.isExternal() ? registration.getExternalClientPhone()
                : registration.getClient().getUser().getPhoneNumber();
    }

    /** class_date + end_time is past, on the deployment's clock. */
    private static boolean hasEnded(com.example.fitlink.schedule.model.ClassSchedule c) {
        return !java.time.LocalDateTime.of(c.getClassDate(), c.getEndTime())
                .isAfter(java.time.LocalDateTime.now());
    }

    private static AuthenticatedUser viewer() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser me ? me : null;
    }
}
