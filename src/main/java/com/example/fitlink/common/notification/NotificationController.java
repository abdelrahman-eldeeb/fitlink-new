package com.example.fitlink.common.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/** Keyed by userId (not profileId) — notify(...) has always addressed users,
 *  so the same inbox works for clients, coaches, gyms and admins alike. */
@RestController
@RequestMapping("/api/users/{userId}/notifications")
@RequiredArgsConstructor
public class NotificationController {

    public record NotificationResponse(
            Long id, String title, String body, Boolean isRead, LocalDateTime createdAt) {}

    public record UnreadCountResponse(long unread) {}

    private final NotificationRepository notificationRepository;

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> list(@PathVariable Long userId) {
        return ResponseEntity.ok(notificationRepository.findByUserId(userId).stream()
                .map(n -> new NotificationResponse(
                        n.getId(), n.getTitle(), n.getBody(), n.getIsRead(), n.getCreatedAt()))
                .toList());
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
}
