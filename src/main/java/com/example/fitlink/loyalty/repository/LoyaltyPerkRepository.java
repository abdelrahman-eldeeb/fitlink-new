package com.example.fitlink.loyalty.repository;

import com.example.fitlink.loyalty.model.LoyaltyPerk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LoyaltyPerkRepository extends JpaRepository<LoyaltyPerk, Long> {

    @Query("SELECT p FROM LoyaltyPerk p ORDER BY p.createdAt DESC")
    List<LoyaltyPerk> findAllOrderByCreatedAtDesc();

    @Query("SELECT p FROM LoyaltyPerk p WHERE p.isActive = true ORDER BY p.pointCost ASC")
    List<LoyaltyPerk> findActiveOrderByPointCostAsc();

    @Query("SELECT p FROM LoyaltyPerk p WHERE p.coach.id = :coachProfileId ORDER BY p.createdAt DESC")
    List<LoyaltyPerk> findByCoachId(@Param("coachProfileId") Long coachProfileId);

    @Query("SELECT p FROM LoyaltyPerk p WHERE p.gym.id = :gymId ORDER BY p.createdAt DESC")
    List<LoyaltyPerk> findByGymId(@Param("gymId") Long gymId);
}
