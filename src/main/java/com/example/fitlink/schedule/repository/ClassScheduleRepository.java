package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ClassScheduleRepository extends JpaRepository<ClassSchedule, Long> {

    @Query("""
            SELECT cs FROM ClassSchedule cs
            WHERE cs.gym.id = :gymId
              AND cs.classDate >= :fromDate
            ORDER BY cs.classDate ASC, cs.startTime ASC
            """)
    List<ClassSchedule> findByGymIdAndClassDateGreaterThanEqualOrderByClassDateAscStartTimeAsc(
            @Param("gymId") Long gymId,
            @Param("fromDate") LocalDate fromDate);
}
