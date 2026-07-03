package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.ApplicationStatus;
import com.example.fitlink.gym.model.CoachApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachApplicationRepository extends JpaRepository<CoachApplication, Long> {

    @Query("SELECT a FROM CoachApplication a WHERE a.gymPosition.id = :gymPositionId")
    List<CoachApplication> findByGymPositionId(@Param("gymPositionId") Long gymPositionId);

    @Query("SELECT a FROM CoachApplication a WHERE a.gymPosition.id = :gymPositionId AND a.status = :status")
    List<CoachApplication> findByGymPositionIdAndStatus(
            @Param("gymPositionId") Long gymPositionId,
            @Param("status") ApplicationStatus status);

    @Query("SELECT COUNT(a) FROM CoachApplication a WHERE a.gymPosition.id = :gymPositionId AND a.status = :status")
    long countByGymPositionIdAndStatus(
            @Param("gymPositionId") Long gymPositionId,
            @Param("status") ApplicationStatus status);

    @Query("SELECT a FROM CoachApplication a WHERE a.coach.id = :coachProfileId")
    List<CoachApplication> findByCoachId(@Param("coachProfileId") Long coachProfileId);
}
