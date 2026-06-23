package com.example.fitlink.health.repository;

import com.example.fitlink.health.model.HealthNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HealthNoteRepository extends JpaRepository<HealthNote, Long> {

    List<HealthNote> findByClientIdOrderByRecordedAtDesc(Long clientProfileId);
}
