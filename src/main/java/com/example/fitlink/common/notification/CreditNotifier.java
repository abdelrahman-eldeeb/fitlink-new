package com.example.fitlink.common.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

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

    /**
     * Money into My Credit. {@code reason} completes "... was added to your
     * My Credit balance after &lt;reason&gt;".
     *
     * <p>NOTE ON TRANSLATION: the sentence frame and the amount translate, the
     * {@code reason} does not. It is free text assembled at each of the fifteen
     * or so call sites ("a session with Ahmed", "a cancelled class") and would
     * need keying at every one of them to localise. Left as a parameter so the
     * frame is at least right in Arabic; keying the reasons is a follow-up.
     */
    public void credited(Long userId, BigDecimal amount, String reason) {
        if (userId == null || isNothing(amount)) return;
        notificationService.notify(userId, "Credit added",
                "EGP " + amount + " was added to your My Credit balance after " + reason + ".",
                "credit.added", Map.of("amount", String.valueOf(amount), "reason", String.valueOf(reason)));
    }

    /** Money out of My Credit, same phrasing convention and the same caveat
     *  about {@code reason}. */
    public void debited(Long userId, BigDecimal amount, String reason) {
        if (userId == null || isNothing(amount)) return;
        notificationService.notify(userId, "Credit used",
                "EGP " + amount + " was taken from your My Credit balance for " + reason + ".",
                "credit.used", Map.of("amount", String.valueOf(amount), "reason", String.valueOf(reason)));
    }

    /** A zero movement isn't worth a notification — free bookings and
     *  membership-covered sessions would otherwise spam the client. */
    private boolean isNothing(BigDecimal amount) {
        return amount == null || amount.compareTo(BigDecimal.ZERO) == 0;
    }
}
