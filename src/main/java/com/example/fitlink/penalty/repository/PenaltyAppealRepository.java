package com.example.fitlink.penalty.repository;

import com.example.fitlink.penalty.model.PenaltyAppeal;
import com.example.fitlink.penalty.model.PenaltyAppealStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PenaltyAppealRepository extends JpaRepository<PenaltyAppeal, Long> {

    @Query("SELECT a FROM PenaltyAppeal a WHERE a.penaltyCharge.id = :chargeId AND a.status = 'PENDING'")
    Optional<PenaltyAppeal> findPendingByChargeId(@Param("chargeId") Long chargeId);

    @Query("SELECT a FROM PenaltyAppeal a WHERE a.penaltyCharge.id = :chargeId ORDER BY a.submittedAt DESC")
    List<PenaltyAppeal> findByChargeId(@Param("chargeId") Long chargeId);

    List<PenaltyAppeal> findByStatusOrderBySubmittedAtAsc(PenaltyAppealStatus status);
}
