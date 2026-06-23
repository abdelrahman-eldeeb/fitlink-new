package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ClassScheduleRepository extends JpaRepository<ClassSchedule, Long> {

    /** US-08 — clients browse a gym's upcoming classes with real-time slot counts. */
    List<ClassSchedule> findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(
            Long gymId, LocalDate fromDate);
}
