package com.example.fitlink.payment.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes the unpaid window.
 *
 * A cash payment nobody marked unpaid within an hour of the session ending is
 * treated as received. Runs every 10 minutes rather than hourly so the window
 * shuts close to when it actually expires.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CashPaymentAutoConfirmScheduler {

    private final CashPaymentService cashPaymentService;
    private final com.example.fitlink.common.scheduling.SchedulerLock schedulerLock;

    @Scheduled(fixedRate = 10 * 60 * 1000)
    public void autoConfirmExpiredCashPayments() {
        // One instance only — see SchedulerLock (§0.2a 8).
        schedulerLock.runExclusively("cash-payment-auto-confirm", () -> {
            int confirmed = cashPaymentService.autoConfirmExpired();
            if (confirmed > 0) {
                log.info("Auto-confirmed {} cash payment(s) past the unpaid window", confirmed);
            }
        });
    }
}
