package com.example.fitlink.common.notification;

import java.util.Map;

/**
 * Placeholder for the real messaging/push/email system (that's a much
 * later story batch - inbox, FCM, SendGrid, etc.). For now, anything that
 * needs to "notify a user" calls this interface so the calling code
 * (e.g. CoachApplicationServiceImpl) doesn't need to change later when the
 * real implementation swaps in - only NotificationServiceImpl does.
 */
public interface NotificationService {

    /**
     * The translatable form, and the one new code should use.
     *
     * <p>The English subject/message are still passed and still stored. They
     * are not redundant: they are what logs show, what any non-i18n surface
     * would read, and the fallback if a key is ever missing from the
     * translation files. The key is what the client actually renders.
     *
     * @param messageKey key under {@code notif.} in the translation files, e.g.
     *                   "booking.created" for notif.booking.created.title/.body
     * @param params     interpolation values only, never a rendered sentence —
     *                   a pre-built phrase would be English again and defeat
     *                   the whole point
     */
    void notify(Long userId, String subject, String message,
                String messageKey, Map<String, String> params);

    /**
     * The translatable form, pointing at the one thing the notification is
     * about (see {@link Notification#getRefType()}), so the bell can open it.
     */
    void notify(Long userId, String subject, String message,
                String messageKey, Map<String, String> params, String refType, Long refId);

    /**
     * Untranslated form, kept for anything not yet migrated. A notification
     * sent this way renders in English regardless of the user's language.
     */
    void notify(Long userId, String subject, String message);
}
