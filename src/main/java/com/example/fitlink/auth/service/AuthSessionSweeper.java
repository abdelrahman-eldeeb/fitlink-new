package com.example.fitlink.auth.service;

import com.example.fitlink.common.scheduling.SchedulerLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Removes sessions that have been dead long enough to be evidence of nothing.
 *
 * <h2>Why this class did not exist (HANDOFF §0.2c 2)</h2>
 * Nothing ever deleted a row from {@code auth_sessions}. Expiry was always
 * enforced from the clock rather than a stored flag — {@code AuthSession.isLive}
 * — so no dead session was ever honoured; the rows simply accumulated, one per
 * sign-in per device, for the life of the deployment. §0.2.6 already named two
 * tables that grow without bound. This was the third, and the only one whose
 * rows are credentials, even spent ones.
 *
 * <h2>Retention, and why it is not zero</h2>
 * A dead session is the answer to "was I signed out, or did something happen to
 * my account" — {@code revokedReason} is the only place a suspension cascade
 * writes itself down, and deleting the row deletes that answer. Thirty days is
 * longer than anyone takes to ask and far shorter than forever.
 *
 * <h2>What this is not</h2>
 * Not a security control. Deleting a spent session does not make anything safer
 * — it was already refused. What makes the credential safer is the absolute
 * lifetime cap in {@link AuthSessionService}, which is the other half of
 * §0.2c 2 and the half that actually ends sessions. This half is housekeeping,
 * and it is worth being clear about which is which.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthSessionSweeper {

    /** How long a dead session is kept so it can still be explained. */
    static final int RETENTION_DAYS = 30;

    private final AuthSessionService authSessionService;
    private final SchedulerLock schedulerLock;

    /** Daily. The rows are dead already, so nothing is urgent about removing
     *  them; the only thing a shorter interval buys is smaller deletes. */
    @Scheduled(fixedRate = 24 * 60 * 60 * 1000)
    public void purgeDeadSessions() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("auth-session-purge", () -> {
            int removed = authSessionService.purgeDeadSessions(RETENTION_DAYS);
            if (removed > 0) {
                log.info("Purged {} session(s) dead for more than {} days",
                        removed, RETENTION_DAYS);
            }
        });
    }
}
