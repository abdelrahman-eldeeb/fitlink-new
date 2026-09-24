package com.example.fitlink.schedule.service;

import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Class registrations only: a client who never confirms attendance shouldn't block
 * the gym's own rating step forever - if a registration is still
 * REGISTERED 30 minutes after the class ended, the system marks it
 * attended on the client's behalf.
 *
 * <p>Session bookings no longer have a counterpart. Their end time completes
 * nothing — a session is COMPLETED only when its coach marks it (owner
 * decision 2026-09-23, BookingLifecycleStatus).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ClassAttendanceAutoCompletionScheduler {

    /** Also where the teaching coach's own marking window closes
     *  (ClassRegistrationServiceImpl.markAttendedAsCoach). */
    static final int GRACE_PERIOD_MINUTES = 30;

    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClassRegistrationService    classRegistrationService;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 5 * 60 * 1000)
    public void autoCompleteOverdueClassRegistrations() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("class-attendance-auto-completion", () -> {
            LocalDateTime cutoff = LocalDateTime.now().minusMinutes(GRACE_PERIOD_MINUTES);
            for (ClassRegistration registration :
                    classRegistrationRepository.findRegisteredForClassesOnOrBefore(LocalDate.now())) {
                LocalDateTime classEnd = registration.getClassSchedule().getClassDate()
                        .atTime(registration.getClassSchedule().getEndTime());
                if (classEnd.isBefore(cutoff)) {
                    // Per registration, so one that can't be completed — a class
                    // cancelled out from under it, a status changed by a concurrent
                    // request — doesn't abort the run and strand every candidate
                    // behind it until someone notices. Each markAttended opens its
                    // own transaction, so a failure rolls back only that row.
                    try {
                        classRegistrationService.markAttended(
                                registration.getClassSchedule().getId(), registration.getClient().getId());
                        log.info("Auto-marked class registration {} attended (class ended {})",
                                registration.getId(), classEnd);
                    } catch (RuntimeException ex) {
                        log.warn("Could not auto-mark class registration {} attended: {}",
                                registration.getId(), ex.getMessage());
                    }
                }
            }
        });
    }
}
