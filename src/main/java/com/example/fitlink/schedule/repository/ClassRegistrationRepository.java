package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ClassRegistrationRepository extends JpaRepository<ClassRegistration, Long> {

    Optional<ClassRegistration> findByClassScheduleIdAndClientId(Long classScheduleId, Long clientProfileId);
}
