package com.example.fitlink.common.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query("SELECT n FROM Notification n WHERE n.userId = :userId ORDER BY n.createdAt DESC")
    List<Notification> findByUserId(@Param("userId") Long userId);

    /** The same, bounded — see PageParams (§0.2a 11). A user's notifications
     *  grow for as long as the account exists and nothing prunes them. */
    @Query("SELECT n FROM Notification n WHERE n.userId = :userId ORDER BY n.createdAt DESC")
    List<Notification> findByUserId(@Param("userId") Long userId,
                                    org.springframework.data.domain.Pageable pageable);

    @Query("SELECT COUNT(n) FROM Notification n WHERE n.userId = :userId AND n.isRead = false")
    long countUnread(@Param("userId") Long userId);

    /** Bulk update so opening the bell is one statement, not N saves. */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.userId = :userId AND n.isRead = false")
    int markAllRead(@Param("userId") Long userId);

    /**
     * Clear the whole inbox in one statement.
     *
     * <p>Scoped by userId rather than taking ids from the caller: the delete is
     * then incapable of touching another user's row even if the endpoint were
     * called with someone else's id in the body.
     */
    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM Notification n WHERE n.userId = :userId")
    int deleteAllForUser(@Param("userId") Long userId);

    /** Same ownership guarantee for a single row: the userId is part of the
     *  predicate, so a mismatched pair deletes nothing rather than someone
     *  else's notification. */
    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM Notification n WHERE n.id = :id AND n.userId = :userId")
    int deleteOneForUser(@Param("id") Long id, @Param("userId") Long userId);

    /** Everything unread about one thing (see Notification.refType) — e.g. the
     *  message notifications of a conversation its reader just opened. Scoped
     *  by userId like the deletes above. */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.userId = :userId "
            + "AND n.refType = :refType AND n.refId = :refId AND n.isRead = false")
    int markReadForRef(@Param("userId") Long userId, @Param("refType") String refType,
                       @Param("refId") Long refId);
}
