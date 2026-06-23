package com.example.fitlink.common.notification;

/**
 * Placeholder for the real messaging/push/email system (that's a much
 * later story batch - inbox, FCM, SendGrid, etc.). For now, anything that
 * needs to "notify a user" calls this interface so the calling code
 * (e.g. CoachApplicationServiceImpl) doesn't need to change later when the
 * real implementation swaps in - only NotificationServiceImpl does.
 */
public interface NotificationService {

    void notify(Long userId, String subject, String message);
}
