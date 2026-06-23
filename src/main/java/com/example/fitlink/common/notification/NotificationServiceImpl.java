package com.example.fitlink.common.notification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * TEMPORARY implementation - just logs. Swap this out once the real
 * notification domain (push via FCM, email via SendGrid, etc.) is built;
 * nothing calling NotificationService.notify(...) will need to change.
 */
@Slf4j
@Service
public class NotificationServiceImpl implements NotificationService {

    @Override
    public void notify(Long userId, String subject, String message) {
        log.info("[NOTIFICATION -> user {}] {}: {}", userId, subject, message);
    }
}
