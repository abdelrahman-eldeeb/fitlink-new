package com.example.fitlink.sessiontype.repository;

import com.example.fitlink.sessiontype.model.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CoachSessionPricingRepository extends JpaRepository<CoachSessionPricing, CoachSessionPricingId> {
    List<CoachSessionPricing> findByCoachId(Long coachProfileId);
    Optional<CoachSessionPricing> findByCoachIdAndSessionTypeId(Long coachProfileId, Long sessionTypeId);
    void deleteByCoachId(Long coachProfileId);
}
