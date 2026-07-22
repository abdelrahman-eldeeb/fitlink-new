package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.CoachPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachPackageRepository extends JpaRepository<CoachPackage, Long> {

    @Query("SELECT p FROM CoachPackage p WHERE p.coach.id = :coachId ORDER BY p.createdAt DESC")
    List<CoachPackage> findByCoachId(@Param("coachId") Long coachId);

    @Query("SELECT p FROM CoachPackage p WHERE p.coach.id = :coachId AND p.isActive = true ORDER BY p.createdAt DESC")
    List<CoachPackage> findActiveByCoachId(@Param("coachId") Long coachId);
}
