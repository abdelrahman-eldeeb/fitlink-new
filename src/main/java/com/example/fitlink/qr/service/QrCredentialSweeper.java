package com.example.fitlink.qr.service;

import com.example.fitlink.common.scheduling.SchedulerLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Removes QR codes that are dead and that nothing points at.
 *
 * <h2>Why this class did not exist until 2026-09-14</h2>
 * Nothing ever deleted a row from {@code qr_credentials}. That was tolerable
 * while a code was minted once per booking or purchase. Since package and
 * membership passes rotate on the device (HANDOFF §0.0), My passes mints a code
 * about every twenty-five seconds while it is open and revokes the one before —
 * a dead row per refresh, for the life of the deployment.
 *
 * <h2>What goes</h2>
 * A REVOKED code, or an ACTIVE one past its expiry (a pass whose app closed
 * before it refreshed stays ACTIVE for good). Neither can be honoured again —
 * expiry is read from the clock, never from a stored flag, see
 * {@link com.example.fitlink.qr.model.QrStatus} — so deleting one changes a
 * late scan's answer from "refused" to "not found" and nothing else.
 *
 * <h2>What stays, whatever its age</h2>
 * <ul>
 *   <li><b>USED.</b> A scan is what takes a package session now, and
 *       {@code existsUsedByBookingId} and
 *       {@code countConfirmedByClientPackageId} read these rows to know one
 *       was taken. One per visit, so they are not what grows.</li>
 *   <li><b>Anything a scan event points at.</b> {@code qr_scan_events} is the
 *       audit trail, its foreign key has no cascade, and whether that table is
 *       kept is still an open decision (HANDOFF §0.2d 4). This does not
 *       pre-empt it.</li>
 *   <li><b>Anything a regenerated code was rotated from</b> — the other
 *       foreign key, and the reissue's lineage. Once the replacement is gone
 *       the original goes too, on a later run.</li>
 * </ul>
 *
 * <h2>Retention</h2>
 * Seven days — owner decision, 2026-09-14. A dead code serves no audit purpose:
 * the scans that matter are the USED rows and the scan events, and both are kept
 * whatever their age (above). It is shorter than
 * {@link com.example.fitlink.auth.service.AuthSessionSweeper}'s thirty, so after
 * a week "why did my code stop working" is answered from the auth session alone.
 *
 * <p>One edge, accepted: a pass that expired more than seven days ago is
 * still its package's ACTIVE row until the client next opens My passes, which
 * revokes it. If that refresh and this delete land in the same instant, the
 * refresh loses its optimistic lock and fails once; the next one succeeds.
 *
 * <h2>What this is not</h2>
 * Not a security control — expiry already refused every row this deletes.
 * Housekeeping.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class QrCredentialSweeper {

    /** How long a dead code is kept so it can still be explained. Public so the purge test pins it. */
    public static final int RETENTION_DAYS = 7;

    private final QrCredentialService credentialService;
    private final SchedulerLock schedulerLock;

    /** Daily. The rows are dead already; a shorter interval buys only smaller deletes. */
    @Scheduled(fixedRate = 24 * 60 * 60 * 1000)
    public void purgeDeadCredentials() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("qr-credential-purge", () -> {
            int removed = credentialService.purgeDead(RETENTION_DAYS);
            if (removed > 0) {
                log.info("Purged {} QR code(s) dead for more than {} days",
                        removed, RETENTION_DAYS);
            }
        });
    }
}
