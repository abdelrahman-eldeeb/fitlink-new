package com.example.fitlink.appeal.repository;

import com.example.fitlink.appeal.model.Appeal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppealRepository extends JpaRepository<Appeal, Long> {

    /** Newest first — what the suspended account's screen shows. */
    @Query("SELECT a FROM Appeal a WHERE a.user.id = :userId ORDER BY a.submittedAt DESC, a.id DESC")
    List<Appeal> findByUserIdOrderBySubmittedAtDesc(@Param("userId") Long userId);

    @Query("SELECT a FROM Appeal a WHERE a.user.id = :userId "
            + "AND a.status = com.example.fitlink.appeal.model.AppealStatus.PENDING")
    Optional<Appeal> findPendingByUserId(@Param("userId") Long userId);

    /** The admin queue, oldest first, with the account it concerns. */
    @Query("SELECT a FROM Appeal a JOIN FETCH a.user "
            + "WHERE a.status = com.example.fitlink.appeal.model.AppealStatus.PENDING "
            + "ORDER BY a.submittedAt ASC, a.id ASC")
    List<Appeal> findPendingWithUser();

    /** Earlier appeals by the accounts in the queue — one query, not one per row. */
    @Query("SELECT a FROM Appeal a WHERE a.user.id IN :userIds "
            + "AND a.status <> com.example.fitlink.appeal.model.AppealStatus.PENDING "
            + "ORDER BY a.submittedAt DESC, a.id DESC")
    List<Appeal> findDecidedByUserIds(@Param("userIds") Collection<Long> userIds);

    /**
     * The suspension ended without anyone deciding the open appeal — lifted
     * from the user list, or timed out. Flushes first, so an appeal just marked
     * APPROVED in the same transaction is already not PENDING here.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Appeal a SET a.status = com.example.fitlink.appeal.model.AppealStatus.CLOSED, "
            + "a.respondedAt = :now WHERE a.user.id = :userId "
            + "AND a.status = com.example.fitlink.appeal.model.AppealStatus.PENDING")
    int closePendingForUser(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
