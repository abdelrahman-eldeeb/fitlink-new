package com.example.fitlink.fitness.service;

import com.example.fitlink.common.scheduling.SchedulerLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes OAuth states that have been expired long enough to be useless.
 *
 * <h2>Why this class did not exist</h2>
 * HANDOFF §0.2c 3. {@code OAuthStateRepository.deleteExpiredBefore} was written
 * with the comment "housekeeping — this table only ever grows otherwise", and
 * nothing ever called it. The fix was already in the repository; what was
 * missing was anything to run it. `oauth_states` accumulated one row per
 * connect attempt for the life of the deployment.
 *
 * <h2>Retention, and why it is not zero</h2>
 * A state is dead ten minutes after it is issued — {@link OAuthStateService#consume}
 * refuses it on {@code expiresAt} — so nothing is protected by keeping the row.
 * What is protected is the <em>diagnostic</em>: `consume` looks up by hash
 * without filtering, precisely so it can distinguish an expired state from a
 * replayed one from a fabricated one. Delete the row at the expiry boundary and
 * every timed-out connect starts reporting as a state that never existed, which
 * is both the less useful answer and the more alarming one. A day of retention
 * keeps the honest answer available for as long as anyone is likely to ask.
 *
 * <h2>Cadence</h2>
 * Every six hours. The table gains a row per connect attempt and loses them a
 * day later, so the steady-state size is a day of traffic no matter how often
 * this runs; a shorter interval would only make the deletes smaller. Six hours
 * means a restart loop cannot leave the table unswept for long.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OAuthStateSweeper {

    /** How long an expired state is kept so "it timed out" stays answerable. */
    static final int RETENTION_HOURS = 24;

    private final OAuthStateService oAuthStateService;
    private final SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 6 * 60 * 60 * 1000)
    public void purgeExpiredStates() {
        // One instance only — see SchedulerLock (§0.2a 8). Two instances racing
        // this would not corrupt anything (a delete of an already-deleted row is
        // a no-op), but there is no reason to pay for the same scan twice.
        schedulerLock.runExclusively("oauth-state-purge", () -> {
            int removed = oAuthStateService.purgeExpired(RETENTION_HOURS);
            if (removed > 0) {
                log.info("Purged {} OAuth state(s) expired more than {}h ago",
                        removed, RETENTION_HOURS);
            }
        });
    }
}
