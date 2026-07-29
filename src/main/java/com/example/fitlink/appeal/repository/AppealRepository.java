package com.example.fitlink.appeal.repository;

import com.example.fitlink.appeal.model.Appeal;
import com.example.fitlink.appeal.model.AppealStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AppealRepository extends JpaRepository<Appeal, Long> {

    @Query("SELECT a FROM Appeal a WHERE a.user.id = :userId ORDER BY a.submittedAt DESC")
    List<Appeal> findByUserIdOrderBySubmittedAtDesc(@Param("userId") Long userId);

    @Query("SELECT a FROM Appeal a WHERE a.user.id = :userId AND a.status = 'PENDING'")
    Optional<Appeal> findPendingByUserId(@Param("userId") Long userId);

    List<Appeal> findByStatusOrderBySubmittedAtAsc(AppealStatus status);
}
