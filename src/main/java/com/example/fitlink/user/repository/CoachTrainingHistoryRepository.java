package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.CoachTrainingHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachTrainingHistoryRepository extends JpaRepository<CoachTrainingHistory, Long> {

    @Query("""
            SELECT h FROM CoachTrainingHistory h
            WHERE h.coach.id = :coachProfileId
            ORDER BY h.startYear DESC, h.endYear DESC
            """)
    List<CoachTrainingHistory> findByCoachId(@Param("coachProfileId") Long coachProfileId);

    void deleteByCoachId(Long coachProfileId);
}
