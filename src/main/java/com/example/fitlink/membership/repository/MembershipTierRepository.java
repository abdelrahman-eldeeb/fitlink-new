package com.example.fitlink.membership.repository;

import com.example.fitlink.membership.model.MembershipTier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MembershipTierRepository extends JpaRepository<MembershipTier, Long> {

    @Query("SELECT t FROM MembershipTier t WHERE t.gym.id = :gymId ORDER BY t.createdAt DESC")
    List<MembershipTier> findByGymId(@Param("gymId") Long gymId);
}
