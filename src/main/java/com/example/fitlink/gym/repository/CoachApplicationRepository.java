package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.ApplicationStatus;
import com.example.fitlink.gym.model.CoachApplication;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CoachApplicationRepository extends JpaRepository<CoachApplication, Long> {

    /** US-03c — gym reviews applications received for one of its positions. */
    List<CoachApplication> findByGymPositionId(Long gymPositionId);

    /** Used when one application is accepted, to find the rest that need
     *  rejecting/deleting if the position is now full (see
     *  CoachApplicationServiceImpl.review()). */
    List<CoachApplication> findByGymPositionIdAndStatus(Long gymPositionId, ApplicationStatus status);

    /** Tells review() whether the position has reached requiredCount yet -
     *  "long" not "int" because count queries in JPA always return long. */
    long countByGymPositionIdAndStatus(Long gymPositionId, ApplicationStatus status);

    /** US-03b — coach views their own application history. */
    List<CoachApplication> findByCoachId(Long coachProfileId);
}
