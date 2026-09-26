package com.example.fitlink.messaging.model;

import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.CoachProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Feature 6 (phase_bv) — the thread between one client and one coach about one
 * package purchase. Never user-to-user: it cannot exist without the
 * {@link ClientPackage} both people are on.
 *
 * <p>The coach is stored rather than read off the package because a gym can
 * reassign a package's coach; the new coach then gets a new conversation and
 * this one keeps its history, read-only. The client of a purchase never
 * changes, and is stored only so the inbox can be listed by index.
 *
 * <p>No status column: whether it can still be written to is derived from the
 * package on every request (PackageMessagingService#closedReason), so it can
 * never disagree with the package.
 *
 * <p>Created only through {@code ConversationRepository.insertIfAbsent}, which
 * is why the columns are not insertable here.
 */
@Entity
@Table(name = "package_conversations")
@Getter
@Setter
@NoArgsConstructor
public class PackageConversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_package_id", nullable = false, updatable = false)
    private ClientPackage clientPackage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_profile_id", nullable = false, updatable = false)
    private CoachProfile coach;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_profile_id", nullable = false, updatable = false)
    private ClientProfile client;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false)
    private LocalDateTime updatedAt;

    /** Written only by the conditional UPDATE in ConversationRepository, so two
     *  sends at once can never leave an older message as "the last one". */
    @Column(name = "last_message_id", insertable = false, updatable = false)
    private Long lastMessageId;

    @Column(name = "last_message_at", insertable = false, updatable = false)
    private LocalDateTime lastMessageAt;

    /** Each side's read watermark: the highest message id it has seen. */
    @Column(name = "client_last_read_message_id", insertable = false, updatable = false)
    private Long clientLastReadMessageId;

    @Column(name = "coach_last_read_message_id", insertable = false, updatable = false)
    private Long coachLastReadMessageId;
}
