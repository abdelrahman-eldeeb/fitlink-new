package com.example.fitlink.schedule.repository;

import com.example.fitlink.schedule.model.ClassRegistration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ClassRegistrationRepository extends JpaRepository<ClassRegistration, Long> {

    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.classSchedule.id = :classScheduleId
              AND r.client.id        = :clientProfileId
            """)
    Optional<ClassRegistration> findByClassScheduleIdAndClientId(
            @Param("classScheduleId") Long classScheduleId,
            @Param("clientProfileId") Long clientProfileId);

    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.client.id = :clientProfileId
            ORDER BY r.classSchedule.classDate DESC, r.classSchedule.startTime DESC
            """)
    List<ClassRegistration> findByClientId(@Param("clientProfileId") Long clientProfileId);

    /** Roster for a gym viewing who's registered for one of its classes. */
    @Query("""
            SELECT r FROM ClassRegistration r
            WHERE r.classSchedule.id = :classScheduleId
            ORDER BY r.registeredAt ASC
            """)
    List<ClassRegistration> findByClassScheduleId(@Param("classScheduleId") Long classScheduleId);

    /** US-30a/US-30b — every registration across all of a gym's classes, for
     *  revenue, attendance-rate, and most-popular-class calculations. */
    @Query("SELECT r FROM ClassRegistration r WHERE r.classSchedule.gym.id = :gymId")
    List<ClassRegistration> findByGymId(@Param("gymId") Long gymId);
}
