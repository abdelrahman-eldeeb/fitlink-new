package com.example.fitlink.schedule.service;

import com.example.fitlink.common.audit.AuditLog;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.payment.repository.PaymentRepository;
import com.example.fitlink.promo.model.PromoContextType;
import com.example.fitlink.promo.service.PromoRedemptionService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.schedule.repository.ClassScheduleRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.waitlist.model.WaitlistEntry;
import com.example.fitlink.waitlist.model.WaitlistStatus;
import com.example.fitlink.waitlist.repository.WaitlistEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Cancels a class that has no coach two hours before it starts — one whose
 * coach was suspended and not replaced (owner decision 2026-09-20; phase_bl),
 * and since 2026-09-24 any class without a coach, including one never given
 * one. One class per call, in its own transaction, so one that fails leaves
 * the rest of the run alone.
 *
 * <h2>What cancelling does</h2>
 * <ul>
 *   <li>The class is deactivated and stamped {@code cancelled_no_coach_at}.
 *       It keeps {@code needs_new_coach}, so it can never take a coach again
 *       (ck_class_schedules_cancelled_no_coach; assignCoach refuses too).</li>
 *   <li>Every REGISTERED place is CANCELLED. An unpaid cash place is simply
 *       gone — nothing was taken, nothing is owed. A promo use comes back, as
 *       for any cancellation on the provider's side.</li>
 *   <li><b>No money moves.</b> A card or credit place's payment stays HELD in
 *       admin credit; QrPayoutService will not send it, and admin refunds it
 *       from "Classes cancelled for no coach" (ClassNoCoachRefundService).</li>
 *   <li>The waitlist is closed (WAITING and OFFERED become EXPIRED).</li>
 *   <li>Its clients, its waitlist and the gym are told.</li>
 * </ul>
 *
 * <h2>Exactly once</h2>
 * The class row is locked and every condition re-read under the lock, so a
 * re-run, a second instance, or the gym assigning a coach at the same moment
 * (assignCoach takes the same lock) see one outcome: cancelled, or staffed.
 * Each paid place's payment row is locked too, so a Send running now either
 * finished before this (and the money is out) or waits and then sees the
 * class cancelled.
 */
@Service
@RequiredArgsConstructor
public class ClassNoCoachCancellationService {

    /** How long before the start a class must have a coach. */
    public static final int HOURS_BEFORE_START = 2;

    private final ClassScheduleRepository classScheduleRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final WaitlistEntryRepository waitlistEntryRepository;
    private final PaymentRepository paymentRepository;
    private final PromoRedemptionService promoRedemptionService;
    private final NotificationService notificationService;
    private final AuditLog auditLog;

    /** The classes due at {@code now}: start − 2h has come, and not ended. */
    @Transactional(readOnly = true)
    public List<Long> due(LocalDateTime now) {
        LocalDateTime cutoff = now.plusHours(HOURS_BEFORE_START);
        return classScheduleRepository.findIdsStillWithoutCoachStartingBy(
                cutoff.toLocalDate(), cutoff.toLocalTime(), now.toLocalDate(), now.toLocalTime());
    }

    /** @return true if this call cancelled it; false if it was not (or no longer) due. */
    @Transactional
    public boolean cancelIfStillWithoutCoach(Long classScheduleId, LocalDateTime now) {
        ClassSchedule schedule = classScheduleRepository.findByIdForUpdate(classScheduleId).orElse(null);
        if (schedule == null || !stillDue(schedule, now)) return false;

        schedule.setIsActive(false);
        schedule.setCancelledNoCoachAt(now);
        // A class that never had a coach is marked too: the flag is what keeps
        // a cancelled class from ever taking a coach (ck_class_schedules_
        // cancelled_no_coach, assignCoach), and what keeps its money from being
        // sent (QrPayoutService.classWithoutItsCoach).
        schedule.setNeedsNewCoach(true);
        classScheduleRepository.save(schedule);

        Map<String, String> params = Map.of("class", String.valueOf(schedule.getClassName()),
                "date", String.valueOf(schedule.getClassDate()));
        List<ClassRegistration> registrations = classRegistrationRepository.findByClassScheduleId(classScheduleId)
                .stream().sorted(Comparator.comparing(ClassRegistration::getId)).toList();
        int cancelled = 0;
        for (ClassRegistration reg : registrations) {
            if (reg.getStatus() != RegistrationStatus.REGISTERED) continue;
            if (reg.isExternal()) {
                // Closed with the class; no payment, no promo, nobody to tell.
                reg.setStatus(RegistrationStatus.CANCELLED);
                reg.setCancelledAt(java.time.LocalDateTime.now());
                reg.setCancelledBy("SYSTEM");
                classRegistrationRepository.save(reg);
                cancelled++;
                continue;
            }
            // Serialises with a Send of this place (QrPayoutService locks the
            // same row, then reads the class); nothing is changed on it.
            paymentRepository.findByClassRegistrationIdForUpdate(reg.getId());
            reg.setStatus(RegistrationStatus.CANCELLED);
            reg.setCancelledAt(java.time.LocalDateTime.now());
            reg.setCancelledBy("SYSTEM");
            classRegistrationRepository.save(reg);
            promoRedemptionService.providerCancelled(PromoContextType.CLASS, reg.getId());
            notificationService.notify(reg.getClient().getUser().getId(), "Class cancelled",
                    "\"" + schedule.getClassName() + "\" on " + schedule.getClassDate() + " was cancelled because "
                            + "the gym had no coach for it. Anything you paid for it is held by FitLink and has "
                            + "not gone to the gym; a refund to your My Credit is being reviewed.",
                    "class.cancelledNoCoach", params);
            cancelled++;
        }

        for (WaitlistStatus status : new WaitlistStatus[]{WaitlistStatus.WAITING, WaitlistStatus.OFFERED}) {
            for (WaitlistEntry entry : waitlistEntryRepository.findByClassScheduleIdAndStatus(classScheduleId, status)) {
                entry.setStatus(WaitlistStatus.EXPIRED);
                waitlistEntryRepository.save(entry);
                notificationService.notify(entry.getClient().getUser().getId(), "Class cancelled",
                        "\"" + schedule.getClassName() + "\" on " + schedule.getClassDate() + " was cancelled "
                                + "because the gym had no coach for it, so its waitlist is closed.",
                        "class.cancelledNoCoachWaitlist", params);
            }
        }

        User manager = schedule.getGym().getManager();
        if (manager != null) {
            notificationService.notify(manager.getId(), "Class cancelled: no coach",
                    "\"" + schedule.getClassName() + "\" on " + schedule.getClassDate() + " still had no coach "
                            + HOURS_BEFORE_START + " hours before it started, so it was cancelled automatically. "
                            + "Its clients were told. Money they paid stays with FitLink for admin to refund.",
                    "class.cancelledNoCoachGym", params);
        }
        auditLog.record("class.cancelledNoCoach", "classScheduleId", classScheduleId,
                "placesCancelled", cancelled);
        return true;
    }

    /** Re-read under the lock: reassigned, deactivated, already cancelled or
     *  already over since the run listed it all mean no. */
    private static boolean stillDue(ClassSchedule s, LocalDateTime now) {
        LocalDateTime start = LocalDateTime.of(s.getClassDate(), s.getStartTime());
        LocalDateTime end = LocalDateTime.of(s.getClassDate(), s.getEndTime());
        return (Boolean.TRUE.equals(s.getNeedsNewCoach()) || s.getCoachProfile() == null)
                && Boolean.TRUE.equals(s.getIsActive())
                && s.getCancelledNoCoachAt() == null
                && !start.minusHours(HOURS_BEFORE_START).isAfter(now)
                && end.isAfter(now);
    }
}
