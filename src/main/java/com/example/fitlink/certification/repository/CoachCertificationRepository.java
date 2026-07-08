package com.example.fitlink.certification.repository;

import com.example.fitlink.certification.model.CoachCertification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachCertificationRepository extends JpaRepository<CoachCertification, Long> {

    /** Used by coach to see their own certifications. */
    @Query("SELECT c FROM CoachCertification c WHERE c.coach.id = :coachProfileId ORDER BY c.uploadedAt DESC")
    List<CoachCertification> findByCoachId(@Param("coachProfileId") Long coachProfileId);

    /** Used by AdminDocumentReview — all certs ordered by upload date. */
    @Query("SELECT c FROM CoachCertification c ORDER BY c.uploadedAt DESC")
    List<CoachCertification> findAllByOrderByUploadedAtDesc();

    /** Used by AdminDocumentReview — certs filtered by status. */
    @Query("SELECT c FROM CoachCertification c WHERE c.status = :status ORDER BY c.uploadedAt DESC")
    List<CoachCertification> findByStatusOrderByUploadedAtDesc(@Param("status") String status);
}
