package com.example.fitlink.common.notification;

import com.example.fitlink.common.web.PageParams;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Keyed by userId (not profileId) — notify(...) has always addressed users,
 *  so the same inbox works for clients, coaches, gyms and admins alike. */
@RestController
@RequestMapping("/api/users/{userId}/notifications")
@RequiredArgsConstructor
public class NotificationController {

    /**
     * @param messageKey null on rows written before notifications were
     *                   translatable; the client falls back to title/body then.
     * @param params     interpolation values for messageKey, already decoded
     *                   from the stored JSON so the client doesn't parse twice.
     * @param refType    what the notification is about ("CONVERSATION"), or
     *                   null; with refId, where tapping it should go.
     */
    public record NotificationResponse(
            Long id, String title, String body, Boolean isRead, LocalDateTime createdAt,
            String messageKey, Map<String, String> params, String refType, Long refId) {}

    public record UnreadCountResponse(long unread) {}

    private final NotificationRepository notificationRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Newest first, bounded by default — see {@link PageParams} for why the
     * bound applies without the caller opting in, and why the response is still
     * a plain array.
     */
    @GetMapping
    public ResponseEntity<List<NotificationResponse>> list(
            @PathVariable Long userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(notificationRepository
                .findByUserId(userId, PageParams.of(page, size).toPageable()).stream()
                .map(n -> new NotificationResponse(
                        n.getId(), n.getTitle(), n.getBody(), n.getIsRead(), n.getCreatedAt(),
                        n.getMessageKey(), readParams(n), n.getRefType(), n.getRefId()))
                .toList());
    }

    /** Unreadable params degrade to none — the key still renders, and its
     *  fallback English body is on the row regardless. */
    private Map<String, String> readParams(Notification n) {
        if (n.getParamsJson() == null || n.getParamsJson().isBlank()) return Map.of();
        try {
            return objectMapper.readValue(n.getParamsJson(), new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** Drives the dot on the bell, so it stays cheap enough to poll. */
    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> unreadCount(@PathVariable Long userId) {
        return ResponseEntity.ok(new UnreadCountResponse(notificationRepository.countUnread(userId)));
    }

    @PatchMapping("/read")
    @Transactional
    public ResponseEntity<UnreadCountResponse> markAllRead(@PathVariable Long userId) {
        notificationRepository.markAllRead(userId);
        return ResponseEntity.ok(new UnreadCountResponse(0));
    }

    /**
     * Dismiss one notification.
     *
     * <p>A hard delete, not an is_dismissed flag: a notification is a message
     * the user has finished with, not a record anything else reads back. The
     * events behind them (bookings, penalties, disputes) are the audit trail
     * and are stored in their own tables regardless.
     *
     * <p>Returns the remaining unread count so the bell's badge updates from
     * the same response instead of needing a follow-up request.
     */
    @DeleteMapping("/{notificationId}")
    @Transactional
    public ResponseEntity<UnreadCountResponse> clearOne(
            @PathVariable Long userId, @PathVariable Long notificationId) {
        notificationRepository.deleteOneForUser(notificationId, userId);
        return ResponseEntity.ok(new UnreadCountResponse(notificationRepository.countUnread(userId)));
    }

    /** Empty the inbox. */
    @DeleteMapping
    @Transactional
    public ResponseEntity<UnreadCountResponse> clearAll(@PathVariable Long userId) {
        notificationRepository.deleteAllForUser(userId);
        return ResponseEntity.ok(new UnreadCountResponse(0));
    }
}
