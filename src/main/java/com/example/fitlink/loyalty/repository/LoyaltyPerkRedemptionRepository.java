package com.example.fitlink.loyalty.repository;

import com.example.fitlink.loyalty.model.LoyaltyPerkRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LoyaltyPerkRedemptionRepository extends JpaRepository<LoyaltyPerkRedemption, Long> {

    @Query("SELECT COUNT(r) FROM LoyaltyPerkRedemption r WHERE r.perk.id = :perkId")
    long countByPerkId(@Param("perkId") Long perkId);

    @Query("SELECT r FROM LoyaltyPerkRedemption r WHERE r.client.id = :clientProfileId ORDER BY r.redeemedAt DESC")
    List<LoyaltyPerkRedemption> findByClientId(@Param("clientProfileId") Long clientProfileId);

    @Query("SELECT r FROM LoyaltyPerkRedemption r WHERE r.perk.id = :perkId ORDER BY r.redeemedAt DESC")
    List<LoyaltyPerkRedemption> findByPerkId(@Param("perkId") Long perkId);
}
