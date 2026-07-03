package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ClassRegistrationRepository extends JpaRepository<ClassRegistration, Long> {

    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.classSchedule.id = :classScheduleId
              AND r.client.id = :clientProfileId
            """)
    Optional<ClassRegistration> findByClassScheduleIdAndClientId(
            @Param("classScheduleId") Long classScheduleId,
            @Param("clientProfileId") Long clientProfileId);
}
