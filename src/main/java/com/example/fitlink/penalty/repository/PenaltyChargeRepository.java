package com.example.fitlink.penalty.repository;

import com.example.fitlink.penalty.model.PenaltyCharge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PenaltyChargeRepository extends JpaRepository<PenaltyCharge, Long> {

    @Query("SELECT p FROM PenaltyCharge p WHERE p.client.id = :clientId AND p.paid = false")
    List<PenaltyCharge> findByClientIdAndPaidFalse(@Param("clientId") Long clientId);

    @Query("SELECT p FROM PenaltyCharge p WHERE p.client.id = :clientId ORDER BY p.createdAt DESC")
    List<PenaltyCharge> findByClientId(@Param("clientId") Long clientId);
}
