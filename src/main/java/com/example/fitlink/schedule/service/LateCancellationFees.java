package com.example.fitlink.schedule.service;

import com.example.fitlink.booking.model.AvailabilitySlot;
import com.example.fitlink.booking.model.Booking;
import com.example.fitlink.booking.model.BookingStatus;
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
    private final PaymentService paymentService;
    private final EarningsCreditService earningsCreditService;
    private final CreditNotifier creditNotifier;

    @Transactional
    public void onGymCancellation(ClassSchedule schedule) {
        List<ClassRegistration> registrations = classRegistrationRepository.findByClassScheduleId(schedule.getId());
        boolean anyoneStillOn = registrations.stream()
                .anyMatch(r -> r.getStatus() == RegistrationStatus.REGISTERED
                        || r.getStatus() == RegistrationStatus.ATTENDED);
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
     * The coach is cancelling somebody's booking on this slot, or is being
     * suspended with this slot still booked. The group-session half of the rule;
     * a no-op for a one-to-one slot.
     */
    @Transactional
    public void onCoachCancellation(AvailabilitySlot slot) {
        if (slot.getMaxClients() == null || slot.getMaxClients() <= 1) return;

        List<Booking> bookings = bookingRepository.findByAvailabilitySlotId(slot.getId());
        boolean anyoneStillOn = bookings.stream()
                .anyMatch(b -> b.getStatus() == BookingStatus.CONFIRMED
                        || b.getStatus() == BookingStatus.COMPLETED);
        if (!anyoneStillOn) return;

        for (Booking booking : bookings) {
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
