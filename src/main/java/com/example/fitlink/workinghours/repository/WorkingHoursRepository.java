package com.example.fitlink.workinghours.repository;

import com.example.fitlink.workinghours.model.WorkingHours;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WorkingHoursRepository extends JpaRepository<WorkingHours, Long> {
    List<WorkingHours> findByCoachId(Long coachProfileId);
    void deleteByCoachId(Long coachProfileId);
}
