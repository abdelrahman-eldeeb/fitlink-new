package com.example.fitlink.classissue.repository;

import com.example.fitlink.classissue.model.ClassIssueReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClassIssueReportRepository extends JpaRepository<ClassIssueReport, Long> {

    @Query("SELECT r FROM ClassIssueReport r WHERE r.status = 'OPEN' ORDER BY r.createdAt ASC")
    List<ClassIssueReport> findOpen();

    @Query("SELECT r FROM ClassIssueReport r WHERE r.gym.id = :gymId ORDER BY r.createdAt DESC")
    List<ClassIssueReport> findByGymId(@Param("gymId") Long gymId);
}
