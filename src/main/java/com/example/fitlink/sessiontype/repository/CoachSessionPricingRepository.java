package com.example.fitlink.sessiontype.repository;

import com.example.fitlink.sessiontype.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CoachSessionPricingRepository extends JpaRepository<CoachSessionPricing, CoachSessionPricingId> {
    List<CoachSessionPricing> findByCoachId(Long coachProfileId);
    Optional<CoachSessionPricing> findByCoachIdAndSessionTypeId(Long coachProfileId, Long sessionTypeId);
    /** Batched for discovery lists (Explore's starting price). */
    List<CoachSessionPricing> findByCoachIdInAndSessionTypeIdIn(Collection<Long> coachProfileIds, Collection<Long> sessionTypeIds);
    void deleteByCoachId(Long coachProfileId);
}
