package com.example.fitlink.schedule.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
import com.example.fitlink.booking.repository.AvailabilitySlotRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.payment.service.EarningsCreditService;
import com.example.fitlink.payment.service.PaymentService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * What happens to a late cancellation's kept half when the provider then
 * cancels the class or group session (owner rules, 2026-09-18).
 *
 * <p>A client who cancels inside two hours gets half back; the other half is
 * held for admin to send to the gym (a class) or the coach (a session). If the
 * provider goes on to cancel:
 * <ul>
 *   <li><b>nobody else was still on it</b> — the provider lost only this
 *       client, so the fee stands and stays sendable;</li>
 *   <li><b>somebody else was</b> — the class or session the fee was for is the
 *       provider's to have cancelled, so the kept half goes back to the client.</li>
 * </ul>
 * "Still on it" means a REGISTERED or ATTENDED place, or a CONFIRMED or
 * COMPLETED booking, at the moment the provider cancels. A place its holder had
 * already cancelled, early or late, does not count — so a class everyone else
 * had left counts as having nobody.
 *
 * <p>Sessions: only a group slot (capacity above one). A one-to-one session was
 * cancelled by the late cancel itself, so nothing the coach does afterwards with
 * the freed slot is "cancelling the session the fee was for".
 *
 * <p>A group session is the coach's to have cancelled only when the <b>whole</b>
 * session is called off (owner rule 2026-09-19): the coach cancels the last
 * booking still on it, or is suspended with somebody still booked. Cancelling
 * one of several clients forfeits nothing. So "one by one until none is left"
 * forfeits on the last one — the coach's cancel that leaves no CONFIRMED or
 * COMPLETED booking on the slot — and a last client who leaves on their own
 * forfeits nothing, whatever the coach cancelled before. Two coach cancels at
 * once take turns on the slot's row lock, so the second one sees the first
 * and the answer does not depend on timing.
 *
 * <p>Called by every path that cancels on the provider's side — class
 * deactivation, a coach cancelling a booking, and the gym's or coach's
 * suspension cascade — <b>before</b> they cancel the remaining places, since
 * those places are what the rule counts. The refund is taken under the
 * payment's row lock and only while the money is still held, so it cannot also
 * be sent. Already sent is logged for admin, not clawed back.
 */
@Component
@RequiredArgsConstructor
public class LateCancellationFees {

    private final ClassRegistrationRepository classRegistrationRepository;
    private final BookingRepository bookingRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final PaymentService paymentService;
    private final EarningsCreditService earningsCreditService;
    private final CreditNotifier creditNotifier;

    @Transactional
    public void onGymCancellation(ClassSchedule schedule) {
        List<ClassRegistration> registrations = classRegistrationRepository.findByClassScheduleId(schedule.getId());
        boolean anyoneStillOn = registrations.stream()
                .anyMatch(r -> r.getStatus() == RegistrationStatus.REGISTERED
                        || r.getStatus() == RegistrationStatus.COMPLETED
                        || r.getStatus() == RegistrationStatus.NO_SHOW);
        if (!anyoneStillOn) return;

        for (ClassRegistration reg : registrations) {
            if (reg.getStatus() != RegistrationStatus.CANCELLED) continue;
            // Zero for every cancelled place that is not a held kept half:
            // early cancels (already REFUNDED), unpaid places, and halves admin
            // has already sent.
            BigDecimal refund = paymentService.refundHeldLateCancellationFee(reg.getId());
            if (refund.signum() <= 0) continue;
            earningsCreditService.moveClient(reg.getClient(), refund);
            creditNotifier.credited(reg.getClient().getUser().getId(), refund,
                    "\"" + schedule.getClassName() + "\" was cancelled by the gym");
        }
    }

    /**
     * The coach is cancelling {@code cancelling}, which is still CONFIRMED. The
     * group-session half of the rule; a no-op for a one-to-one slot, and for any
     * cancel that leaves somebody else still on the session.
     */
    @Transactional
    public void onCoachCancellation(Booking cancelling) {
        AvailabilitySlot slot = cancelling.getAvailabilitySlot();
        if (!groupSlot(slot)) return;
        // Serialises the coach's cancels on this slot (booking a seat takes the
        // same lock), so of two last cancels the second counts the first.
        availabilitySlotRepository.findByIdForUpdate(slot.getId());
        if (bookingRepository.countStillOnSlotExcept(slot.getId(), cancelling.getId()) > 0) return;
        refundKeptHalves(slot);
    }

    /**
     * The coach is being suspended with this slot still booked: the session is
     * off for everyone on it. Called before the cascade cancels the bookings,
     * which are what "still booked" counts.
     */
    @Transactional
    public void onCoachSuspension(AvailabilitySlot slot) {
        if (!groupSlot(slot)) return;
        boolean anyoneStillOn = bookingRepository.findByAvailabilitySlotId(slot.getId()).stream()
                .anyMatch(b -> b.getStatus() == BookingStatus.CONFIRMED
                        || b.getStatus() == BookingStatus.COMPLETED);
        if (!anyoneStillOn) return;
        refundKeptHalves(slot);
    }

    private static boolean groupSlot(AvailabilitySlot slot) {
        return slot.getMaxClients() != null && slot.getMaxClients() > 1;
    }

    private void refundKeptHalves(AvailabilitySlot slot) {
        for (Booking booking : bookingRepository.findByAvailabilitySlotId(slot.getId())) {
            if (booking.getStatus() != BookingStatus.CANCELLED) continue;
            // Zero for anything that is not a held kept half, as above.
            BigDecimal refund = paymentService.refundHeldLateCancellationFeeForBooking(booking.getId());
            if (refund.signum() <= 0) continue;
            earningsCreditService.moveClient(booking.getClient(), refund);
            creditNotifier.credited(booking.getClient().getUser().getId(), refund,
                    "the group session on " + slot.getSlotDate() + " was cancelled by the coach");
        }
    }
}
