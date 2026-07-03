package com.example.fitlink.health.repository;

import com.example.fitlink.health.model.HealthNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HealthNoteRepository extends JpaRepository<HealthNote, Long> {

    @Query("SELECT n FROM HealthNote n WHERE n.client.id = :clientProfileId ORDER BY n.recordedAt DESC")
    List<HealthNote> findByClientIdOrderByRecordedAtDesc(@Param("clientProfileId") Long clientProfileId);
}
