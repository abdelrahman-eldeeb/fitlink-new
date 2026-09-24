package com.example.fitlink.schedule.service;

import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.model.ClassSchedule;
import com.example.fitlink.schedule.model.RegistrationStatus;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.waitlist.model.WaitlistEntry;
import com.example.fitlink.waitlist.model.WaitlistStatus;
import com.example.fitlink.waitlist.repository.WaitlistEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Tells a class's people that its coach changed (owner decision 2026-09-19).
 *
 * <p>"Its people" is every client holding a REGISTERED place and every client
 * on its waitlist still in play (WAITING or OFFERED) — each once, whatever
 * they hold. A cancelled place or a waitlist entry that is over hears nothing.
 * A class that has already ended is history, and nobody is told about it.
 *
 * <p>One key per kind of change, so the text can say what actually happened:
 * <ul>
 *   <li>{@code class.coachBeingReplaced} — taken off a suspended coach, no
 *       successor yet. Says the coach "can't teach it", never why: a client
 *       has no business with another account's suspension;</li>
 *   <li>{@code class.coachReplaced} — one coach swapped for another;</li>
 *   <li>{@code class.coachAssigned} — a coach where there was none;</li>
 *   <li>{@code class.coachRemoved} — the gym unassigned the coach.</li>
 * </ul>
 * Called before the change is saved or after, as long as the old and new
 * coach are passed explicitly; the same coach in and out is no change.
 */
@Component
@RequiredArgsConstructor
public class ClassCoachChangeNotifier {

    private final ClassRegistrationRepository classRegistrationRepository;
    private final WaitlistEntryRepository waitlistEntryRepository;
    private final NotificationService notificationService;

    /** Taken off a suspended coach, waiting for the gym to assign another. */
    public void beingReplaced(ClassSchedule schedule, CoachProfile suspended) {
        String coach = nameOf(suspended);
        tell(schedule, "Coach being replaced",
                coach + " can't teach \"" + schedule.getClassName() + "\" on " + schedule.getClassDate()
                        + " any more. The gym is finding a new coach; your place is kept.",
                "class.coachBeingReplaced", Map.of("coach", coach));
    }

    /** The gym assigned, reassigned or unassigned the coach. */
    public void changed(ClassSchedule schedule, CoachProfile from, CoachProfile to) {
        Long fromId = from != null ? from.getId() : null;
        Long toId = to != null ? to.getId() : null;
        if (java.util.Objects.equals(fromId, toId)) return;
        String cls = "\"" + schedule.getClassName() + "\" on " + schedule.getClassDate();
        if (from != null && to != null) {
            tell(schedule, "New coach for your class",
                    cls + " will now be taught by " + nameOf(to) + " instead of " + nameOf(from) + ".",
                    "class.coachReplaced", Map.of("oldCoach", nameOf(from), "newCoach", nameOf(to)));
        } else if (to != null) {
            tell(schedule, "Coach assigned to your class",
                    cls + " will be taught by " + nameOf(to) + ".",
                    "class.coachAssigned", Map.of("coach", nameOf(to)));
        } else {
            tell(schedule, "Coach changed for your class",
                    nameOf(from) + " is no longer teaching " + cls + ". The gym will say who takes it; "
                            + "your place is kept.",
                    "class.coachRemoved", Map.of("coach", nameOf(from)));
        }
    }

    private void tell(ClassSchedule schedule, String title, String body, String key, Map<String, String> extra) {
        if (!LocalDateTime.of(schedule.getClassDate(), schedule.getEndTime()).isAfter(LocalDateTime.now())) return;
        Set<Long> users = new LinkedHashSet<>();
        for (ClassRegistration r : classRegistrationRepository.findByClassScheduleId(schedule.getId())) {
            // An external attendee has no FitLink account to tell.
            if (r.getStatus() == RegistrationStatus.REGISTERED && !r.isExternal()) users.add(r.getClient().getUser().getId());
        }
        for (WaitlistStatus status : new WaitlistStatus[]{WaitlistStatus.WAITING, WaitlistStatus.OFFERED}) {
            for (WaitlistEntry e : waitlistEntryRepository.findByClassScheduleIdAndStatus(schedule.getId(), status)) {
                users.add(e.getClient().getUser().getId());
            }
        }
        Map<String, String> params = new java.util.HashMap<>(extra);
        params.put("class", String.valueOf(schedule.getClassName()));
        params.put("date", String.valueOf(schedule.getClassDate()));
        for (Long user : users) notificationService.notify(user, title, body, key, params);
    }

    private static String nameOf(CoachProfile coach) {
        return String.valueOf(coach.getUser().getFullName());
    }
}
