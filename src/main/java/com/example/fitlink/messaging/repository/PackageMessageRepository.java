package com.example.fitlink.messaging.repository;

import com.example.fitlink.messaging.model.PackageMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PackageMessageRepository extends JpaRepository<PackageMessage, Long> {

    /** A page of history, newest first. {@code before} is the oldest id the
     *  caller already has (keyset paging — stable while new messages arrive,
     *  which page/offset is not); Long.MAX_VALUE for the newest page. */
    @Query("SELECT m FROM PackageMessage m WHERE m.conversationId = :conversationId AND m.id < :before "
            + "ORDER BY m.id DESC")
    List<PackageMessage> findPage(@Param("conversationId") Long conversationId,
                                  @Param("before") Long before, Pageable pageable);
}
