package com.example.fitlink.inquiry.repository;

import com.example.fitlink.inquiry.model.CoachInquiry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachInquiryRepository extends JpaRepository<CoachInquiry, Long> {

    @Query("SELECT i FROM CoachInquiry i WHERE i.coach.id = :coachProfileId")
    List<CoachInquiry> findByCoachId(@Param("coachProfileId") Long coachProfileId);

    @Query("SELECT i FROM CoachInquiry i WHERE i.client.id = :clientProfileId")
    List<CoachInquiry> findByClientId(@Param("clientProfileId") Long clientProfileId);
}
