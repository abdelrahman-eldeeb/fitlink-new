package com.example.fitlink.pkg.service;

import com.example.fitlink.membership.service.ClientMembershipService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * A cash purchase sits PENDING until the coach or gym confirms the money
 * arrived. Nothing forces them to answer, so an unpaid purchase would
 * otherwise block the client from buying anything else at that gym forever
 * (see ClientPackageServiceImpl.hasActivePurchaseAtGym, which deliberately
 * counts PENDING). This sweep closes that off: after the grace period the
 * purchase is auto-rejected, freeing the client to buy again.
 *
 * REJECTED is terminal and identical to a manual rejection, so a swept
 * purchase can't later be resurrected by a late confirmation.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StaleCashPurchaseSweeper {

    /** How long a coach/gym has to confirm they were paid in cash. */
    static final int GRACE_PERIOD_DAYS = 5;

    private final ClientPackageService    clientPackageService;
    private final ClientMembershipService clientMembershipService;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    /** Hourly is plenty for a 5-day deadline, and keeps the query cheap. */
    @Scheduled(fixedRate = 60 * 60 * 1000)
    public void sweepUnconfirmedCashPurchases() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("stale-cash-purchase-sweep", () -> {
            int packages = clientPackageService.sweepStalePendingPayments(GRACE_PERIOD_DAYS);
            int memberships = clientMembershipService.sweepStalePendingPayments(GRACE_PERIOD_DAYS);
            if (packages > 0 || memberships > 0) {
                log.info("Auto-rejected {} package and {} membership cash purchase(s) unconfirmed after {} days",
                        packages, memberships, GRACE_PERIOD_DAYS);
            }
        });
    }
}
