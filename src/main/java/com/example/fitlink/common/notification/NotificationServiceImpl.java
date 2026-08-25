package com.example.fitlink.common.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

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
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    @Transactional
    public void notify(Long userId, String subject, String message) {
        notify(userId, subject, message, null, null);
    }

    @Override
    @Transactional
    public void notify(Long userId, String subject, String message,
                       String messageKey, Map<String, String> params) {
        log.info("[NOTIFICATION -> user {}] {}: {}", userId, subject, message);
        if (userId == null) return;

        notificationRepository.save(Notification.builder()
                .userId(userId)
                .title(truncate(subject, MAX_TITLE))
                .body(truncate(message, MAX_BODY))
                .messageKey(messageKey)
                .paramsJson(serialize(params, messageKey))
                .build());
    }

    /**
     * Params as a JSON object, or null when there are none.
     *
     * <p>A serialization failure drops the params rather than the notification:
     * the row still carries its English title/body, so the user gets the
     * message. Losing the whole notification — and rolling back the booking or
     * payment that triggered it — over a map that would not encode is a far
     * worse trade.
     */
    private String serialize(Map<String, String> params, String messageKey) {
        if (params == null || params.isEmpty()) return null;
        // Map.of rejects null values, so call sites wrap optional text in
        // String.valueOf — which turns a missing reason into the four letters
        // "null". Dropped here rather than at forty call sites: an absent
        // parameter renders as nothing, which is what the sentence wants.
        Map<String, String> cleaned = params.entrySet().stream()
                .filter(e -> e.getValue() != null && !"null".equals(e.getValue()))
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        if (cleaned.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(cleaned);
        } catch (JsonProcessingException e) {
            log.warn("Could not serialize notification params for key {}", messageKey, e);
            return null;
        }
    }

    private String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
