package com.example.fitlink.nutrition.repository;

import com.example.fitlink.nutrition.model.GroceryTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GroceryTemplateRepository extends JpaRepository<GroceryTemplate, Long> {

    @Query("SELECT t FROM GroceryTemplate t WHERE t.coach.id = :coachProfileId "
            + "ORDER BY t.createdAt DESC")
    List<GroceryTemplate> findByCoachIdOrderByCreatedAtDesc(@Param("coachProfileId") Long coachProfileId);
}
