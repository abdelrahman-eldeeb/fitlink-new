package com.example.fitlink.common.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Every movement in a client's My Credit balance tells them what changed and
 * why. Centralised so the wording stays consistent across the many places that
 * touch credit — refunds, penalties, dispute payouts, suspension cascades —
 * and so a new credit path only has to remember one call.
 */
@Component
@RequiredArgsConstructor
public class CreditNotifier {

    private final NotificationService notificationService;

    /** Money into My Credit. {@code reason} completes "... was added to your
     *  My Credit balance after <reason>". */
    public void credited(Long userId, BigDecimal amount, String reason) {
        if (userId == null || isNothing(amount)) return;
        notificationService.notify(userId, "Credit added",
                "EGP " + amount + " was added to your My Credit balance after " + reason + ".");
    }

    /** Money out of My Credit, same phrasing convention. */
    public void debited(Long userId, BigDecimal amount, String reason) {
        if (userId == null || isNothing(amount)) return;
        notificationService.notify(userId, "Credit used",
                "EGP " + amount + " was taken from your My Credit balance for " + reason + ".");
    }

    /** A zero movement isn't worth a notification — free bookings and
     *  membership-covered sessions would otherwise spam the client. */
    private boolean isNothing(BigDecimal amount) {
        return amount == null || amount.compareTo(BigDecimal.ZERO) == 0;
    }
}
