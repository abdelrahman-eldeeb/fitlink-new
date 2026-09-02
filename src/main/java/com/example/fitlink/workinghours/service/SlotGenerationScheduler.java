package com.example.fitlink.workinghours.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps every coach's bookable slots a full window ahead.
 *
 * Slots are generated from working hours for a fixed number of days. Without a
 * daily top-up that window never moves: a coach who set their hours once would
 * watch their availability shrink by a day at a time until clients could no
 * longer book them at all, with nothing in the UI to explain why.
 *
 * Runs on startup and then daily. It is safe to run repeatedly — generation
 * skips any slot that already exists.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlotGenerationScheduler {

    private final WorkingHoursService workingHoursService;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 24 * 60 * 60 * 1000)
    public void topUpSlots() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("slot-generation", () -> {
            int coaches = workingHoursService.topUpRollingWindow();
            if (coaches > 0) {
                log.info("Topped up the {}-day slot window for {} coach(es)",
                        WorkingHoursService.GENERATION_HORIZON_DAYS, coaches);
            }
        });
    }
}
