package com.example.fitlink.certification.repository;

import com.example.fitlink.certification.model.CoachCertification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CoachCertificationRepository extends JpaRepository<CoachCertification, Long> {

    List<CoachCertification> findByCoachIdOrderByUploadedAtDesc(Long coachProfileId);

    /** Used by admin document listing - finds all certs across all coaches
     *  that have a given status, or all if status is null. */
    List<CoachCertification> findByStatusOrderByUploadedAtDesc(String status);

    List<CoachCertification> findAllByOrderByUploadedAtDesc();
}
