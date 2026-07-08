package com.example.fitlink.certification.repository;

import com.example.fitlink.certification.model.CoachCertification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachCertificationRepository extends JpaRepository<CoachCertification, Long> {

    /** coach is a @ManyToOne CoachProfile — explicit @Query avoids traversal bugs in Hibernate 6 */
    @Query("SELECT c FROM CoachCertification c WHERE c.coach.id = :coachProfileId ORDER BY c.uploadedAt DESC")
    List<CoachCertification> findByCoachId(@Param("coachProfileId") Long coachProfileId);
}
