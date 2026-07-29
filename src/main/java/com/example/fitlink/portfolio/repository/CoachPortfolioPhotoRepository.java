package com.example.fitlink.portfolio.repository;

import com.example.fitlink.portfolio.model.CoachPortfolioPhoto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachPortfolioPhotoRepository extends JpaRepository<CoachPortfolioPhoto, Long> {

    @Query("SELECT p FROM CoachPortfolioPhoto p WHERE p.coach.id = :coachProfileId ORDER BY p.createdAt DESC")
    List<CoachPortfolioPhoto> findByCoachId(@Param("coachProfileId") Long coachProfileId);
}
