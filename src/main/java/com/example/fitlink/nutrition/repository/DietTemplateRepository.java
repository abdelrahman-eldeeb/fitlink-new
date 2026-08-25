package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.DietTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DietTemplateRepository extends JpaRepository<DietTemplate, Long> {

    @Query("SELECT t FROM DietTemplate t WHERE t.coach.id = :coachProfileId ORDER BY t.createdAt DESC")
    List<DietTemplate> findByCoachIdOrderByCreatedAtDesc(@Param("coachProfileId") Long coachProfileId);
}
