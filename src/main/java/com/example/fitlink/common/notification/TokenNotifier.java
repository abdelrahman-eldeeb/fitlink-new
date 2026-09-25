package com.example.fitlink.common.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Every movement of a client's FitLink Tokens tells them what changed and why —
 * the Token counterpart of {@link CreditNotifier}, with the same convention and
 * the same caveat: the frame and the number translate, the free-text
 * {@code reason} does not.
 */
@Component
@RequiredArgsConstructor
public class TokenNotifier {

    private final NotificationService notificationService;

    public void added(Long userId, int tokens, String reason) {
        if (userId == null || tokens <= 0) return;
        notificationService.notify(userId, "Tokens added",
                tokens + " FitLink Tokens were added to your wallet after " + reason + ".",
                "tokens.added", Map.of("tokens", String.valueOf(tokens), "reason", String.valueOf(reason)));
    }

    public void used(Long userId, int tokens, String reason) {
        if (userId == null || tokens <= 0) return;
        notificationService.notify(userId, "Tokens used",
                tokens + " FitLink Tokens were taken from your wallet for " + reason + ".",
                "tokens.used", Map.of("tokens", String.valueOf(tokens), "reason", String.valueOf(reason)));
    }

    public void removed(Long userId, int tokens, String reason) {
        if (userId == null || tokens <= 0) return;
        notificationService.notify(userId, "Tokens removed",
                tokens + " FitLink Tokens were removed from your wallet by FitLink: " + reason + ".",
                "tokens.removed", Map.of("tokens", String.valueOf(tokens), "reason", String.valueOf(reason)));
    }
}
