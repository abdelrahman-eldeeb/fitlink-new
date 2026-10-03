package com.example.fitlink.workinghours.repository;

import com.example.fitlink.workinghours.model.WorkingHours;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WorkingHoursRepository extends JpaRepository<WorkingHours, Long> {

    // Bug fix: the field is `coach` (a CoachProfile), not `coachId`.
    // Spring Data traverses associations with underscore notation: coach_Id
    // means "navigate coach, then get id". Plain `findByCoachId` doesn't
    // compile because there's no `coachId` property on WorkingHours.
    @Query("SELECT w FROM WorkingHours w WHERE w.coach.id = :coachProfileId")
    List<WorkingHours> findByCoachId(@Param("coachProfileId") Long coachProfileId);

    // deleteBy* with association traversal also needs an explicit query +
    // @Modifying to work correctly, otherwise Spring can't derive the DELETE
    // statement from the method name when the field is a nested entity.
    @Modifying
    @Query("DELETE FROM WorkingHours w WHERE w.coach.id = :coachProfileId")
    void deleteByCoachId(@Param("coachProfileId") Long coachProfileId);

    /** One delivery mode's rows only — a gym replaces the in-person week and
     *  leaves the coach's online one alone. */
    @Modifying
    @Query("DELETE FROM WorkingHours w WHERE w.coach.id = :coachProfileId AND w.deliveryMode = :mode")
    void deleteByCoachIdAndMode(@Param("coachProfileId") Long coachProfileId,
                                @Param("mode") com.example.fitlink.workinghours.model.DeliveryMode mode);
}
