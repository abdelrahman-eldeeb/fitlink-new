package com.example.fitlink.membership.repository;

import com.example.fitlink.membership.model.MembershipTier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MembershipTierRepository extends JpaRepository<MembershipTier, Long> {

    @Query("SELECT t FROM MembershipTier t WHERE t.gym.id = :gymId ORDER BY t.createdAt DESC")
    List<MembershipTier> findByGymId(@Param("gymId") Long gymId);

    /** Active tiers that cover the whole gym (not one coach), for these gyms —
     *  Explore's "From EGP … / month", batched for the list. */
    @Query("""
            SELECT t FROM MembershipTier t
            WHERE t.gym.id IN :gymIds AND t.isActive = true AND t.coachProfile IS NULL
            """)
    List<MembershipTier> findActiveGymWideByGymIds(@Param("gymIds") java.util.Collection<Long> gymIds);
}
