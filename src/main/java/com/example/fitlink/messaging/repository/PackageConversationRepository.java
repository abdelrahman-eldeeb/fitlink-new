package com.example.fitlink.messaging.repository;

import com.example.fitlink.messaging.model.PackageConversation;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PackageConversationRepository extends JpaRepository<PackageConversation, Long> {

    /** Everything a response needs, in one statement: the package and what it
     *  was bought from, and both people with their accounts. */
    String WITH_PARTIES = """
            SELECT c FROM PackageConversation c
            JOIN FETCH c.clientPackage p JOIN FETCH p.coachPackage
            JOIN FETCH p.coach pc JOIN FETCH pc.user
            JOIN FETCH c.coach co JOIN FETCH co.user coUser
            JOIN FETCH c.client cl JOIN FETCH cl.user clUser
            """;

    /**
     * Opening a conversation twice at once must not make two. The unique
     * constraint decides, and ON CONFLICT makes the loser a no-op instead of an
     * error that would abort its transaction.
     */
    @Modifying
    @Query(value = """
            INSERT INTO package_conversations (client_package_id, coach_profile_id, client_profile_id)
            VALUES (:clientPackageId, :coachProfileId, :clientProfileId)
            ON CONFLICT (client_package_id, coach_profile_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("clientPackageId") Long clientPackageId,
                       @Param("coachProfileId") Long coachProfileId,
                       @Param("clientProfileId") Long clientProfileId);

    @Query(WITH_PARTIES + " WHERE p.id = :clientPackageId AND co.id = :coachProfileId")
    Optional<PackageConversation> findForPackageAndCoach(@Param("clientPackageId") Long clientPackageId,
                                                         @Param("coachProfileId") Long coachProfileId);

    @Query(WITH_PARTIES + " WHERE c.id = :id")
    Optional<PackageConversation> findWithParties(@Param("id") Long id);

    /** The caller's inbox — as the client or as the coach — most recent first;
     *  a conversation opened but never written in sorts by when it was opened. */
    @Query(WITH_PARTIES + """
             WHERE coUser.id = :userId OR clUser.id = :userId
             ORDER BY COALESCE(c.lastMessageAt, c.createdAt) DESC, c.id DESC
            """)
    List<PackageConversation> findInboxOf(@Param("userId") Long userId, Pageable pageable);

    /** Moves the "last message" pointer forward only, so two sends at once can
     *  never leave the older one on top. */
    @Modifying
    @Query(value = """
            UPDATE package_conversations
               SET last_message_id = :messageId, last_message_at = :at, updated_at = now()
             WHERE id = :id AND (last_message_id IS NULL OR last_message_id < :messageId)
            """, nativeQuery = true)
    int advanceLastMessage(@Param("id") Long id, @Param("messageId") Long messageId,
                           @Param("at") LocalDateTime at);

    /** Read watermarks only ever move forward, so a stale tab can't mark
     *  newer messages unread again. */
    @Modifying
    @Query(value = """
            UPDATE package_conversations
               SET client_last_read_message_id = GREATEST(COALESCE(client_last_read_message_id, 0), :messageId)
             WHERE id = :id
            """, nativeQuery = true)
    int markReadByClient(@Param("id") Long id, @Param("messageId") Long messageId);

    @Modifying
    @Query(value = """
            UPDATE package_conversations
               SET coach_last_read_message_id = GREATEST(COALESCE(coach_last_read_message_id, 0), :messageId)
             WHERE id = :id
            """, nativeQuery = true)
    int markReadByCoach(@Param("id") Long id, @Param("messageId") Long messageId);

    /**
     * Unread per conversation for one reader, for a whole page of conversations
     * in one statement: the other side's messages above the reader's
     * watermark. Rows only for conversations with something unread.
     */
    @Query("""
            SELECT c.id, COUNT(m) FROM PackageConversation c, PackageMessage m
             WHERE m.conversationId = c.id AND c.id IN :ids AND m.senderUserId <> :userId
               AND m.id > COALESCE(CASE WHEN c.client.user.id = :userId
                                        THEN c.clientLastReadMessageId
                                        ELSE c.coachLastReadMessageId END, 0)
             GROUP BY c.id
            """)
    List<Object[]> unreadCounts(@Param("ids") Collection<Long> ids, @Param("userId") Long userId);
}
