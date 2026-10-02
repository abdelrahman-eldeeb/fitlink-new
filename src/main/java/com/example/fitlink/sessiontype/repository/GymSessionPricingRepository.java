package com.example.fitlink.sessiontype.repository;

import com.example.fitlink.sessiontype.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GymSessionPricingRepository extends JpaRepository<GymSessionPricing, GymSessionPricingId> {
    List<GymSessionPricing> findByGymId(Long gymId);
    Optional<GymSessionPricing> findByGymIdAndSessionTypeId(Long gymId, Long sessionTypeId);
    /** Batched for discovery lists (a gym coach's fallback price). */
    List<GymSessionPricing> findByGymIdInAndSessionTypeIdIn(Collection<Long> gymIds, Collection<Long> sessionTypeIds);
    void deleteByGymId(Long gymId);
}
