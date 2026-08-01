package com.example.fitlink.common.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists each message so it can be read under the bell on Home, and keeps
 * the log line that used to be the whole implementation — handy when tracing
 * why a notification fired.
 *
 * Push/email (FCM, SendGrid) would layer on here; nothing calling
 * NotificationService.notify(...) needs to change for that.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    /** Matches the column length; a truncated message beats a failed insert
     *  rolling back the business transaction that triggered it. */
    private static final int MAX_BODY = 1000;
    private static final int MAX_TITLE = 150;

    private final NotificationRepository notificationRepository;

    @Override
    @Transactional
    public void notify(Long userId, String subject, String message) {
        log.info("[NOTIFICATION -> user {}] {}: {}", userId, subject, message);
        if (userId == null) return;

        notificationRepository.save(Notification.builder()
                .userId(userId)
                .title(truncate(subject, MAX_TITLE))
                .body(truncate(message, MAX_BODY))
                .build());
    }

    private String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
