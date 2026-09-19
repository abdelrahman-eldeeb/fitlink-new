package com.example.fitlink.schedule.service;

import com.example.fitlink.common.scheduling.SchedulerLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Every five minutes, cancels each class still waiting for a new coach whose
 * start is two hours away or less (owner decision 2026-09-20; the work is
 * ClassNoCoachCancellationService's).
 *
 * <p>So a class flagged with more than two hours to go is cancelled within
 * five minutes of start − 2h unless the gym assigns a coach first; one flagged
 * with less than two hours to go — or already started — is cancelled on the
 * next run. One that has already ended is left alone.
 *
 * <p>Times are the deployment's local time (Africa/Cairo, fitlink.time-zone),
 * like every other class time.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ClassNoCoachCancellationScheduler {

    private final ClassNoCoachCancellationService cancellationService;
    private final SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 5 * 60 * 1000)
    public void cancelClassesStillWithoutCoach() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("class-no-coach-cancellation", () -> cancelDue(LocalDateTime.now()));
    }

    /** One run against {@code now}; the tests drive it with a fixed clock.
     *  @return how many classes this run cancelled */
    public int cancelDue(LocalDateTime now) {
        int cancelled = 0;
        for (Long id : cancellationService.due(now)) {
            // Per class, so one that cannot be cancelled does not strand the
            // rest until the next run.
            try {
                if (cancellationService.cancelIfStillWithoutCoach(id, now)) {
                    cancelled++;
                    log.info("Cancelled class {}: still no coach {}h before its start", id,
                            ClassNoCoachCancellationService.HOURS_BEFORE_START);
                }
            } catch (RuntimeException ex) {
                log.warn("Could not cancel class {} for having no coach: {}", id, ex.getMessage());
            }
        }
        return cancelled;
    }
}
