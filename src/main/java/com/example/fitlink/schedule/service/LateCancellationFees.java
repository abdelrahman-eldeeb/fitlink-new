package com.example.fitlink.schedule.service;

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
 * What happens to a late class cancellation's kept half when the gym then
 * cancels the class (owner rule, 2026-09-18).
 *
 * <p>A client who cancels inside two hours gets half back; the other half is
 * held for admin to send to the gym. If the gym goes on to cancel the class:
 * <ul>
 *   <li><b>nobody else was still on it</b> — the gym lost only this client, so
 *       the fee stands and stays sendable;</li>
 *   <li><b>somebody else was</b> — the class the fee was for is the gym's to
 *       have cancelled, so the kept half goes back to the client.</li>
 * </ul>
 * "Still on it" means a REGISTERED or ATTENDED registration at the moment the
 * gym cancels. A place its holder had already cancelled, early or late, does
 * not count — so a class everyone else had left counts as having nobody.
 *
 * <p>Called by every path that cancels a class on the gym's side (deactivation
 * and the gym's suspension cascade), <b>before</b> they cancel the remaining
 * places, since those places are what the rule counts. The refund is taken
 * under the payment's row lock and only while the money is still held, so it
 * cannot also be sent. Already sent is logged for admin, not clawed back.
 */
@Component
@RequiredArgsConstructor
public class LateCancellationFees {

    private final ClassRegistrationRepository classRegistrationRepository;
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
}
