package com.example.fitlink.common.notification;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** A single in-app message for one user, shown under the bell on Home.
 *
 *  userId is a plain column rather than a @ManyToOne so notify(...) stays a
 *  single insert with no User lookup — it's called from inside many other
 *  transactions and shouldn't add a read to each one. */
@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notifications_user_created", columnList = "user_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 1000)
    private String body;

    /** i18n key the client renders, e.g. "booking.created". Null on rows
     *  written before translation existed — those fall back to title/body. */
    @Column(name = "message_key", length = 100)
    private String messageKey;

    /** JSON object of interpolation values for {@link #messageKey}, never a
     *  rendered sentence: {"coach":"Ahmed","time":"18:00"}. */
    @Column(name = "params_json", columnDefinition = "TEXT")
    private String paramsJson;

    @Column(name = "is_read", nullable = false)
    @Builder.Default
    private Boolean isRead = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
