package com.example.fitlink.rating.repository;

import com.example.fitlink.rating.model.GymRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GymRatingRepository extends JpaRepository<GymRating, Long> {

    @Query("SELECT r FROM GymRating r WHERE r.classRegistration.id = :classRegistrationId")
    Optional<GymRating> findByClassRegistrationId(@Param("classRegistrationId") Long classRegistrationId);

    @Query("SELECT r FROM GymRating r WHERE r.gym.id = :gymId ORDER BY r.createdAt DESC")
    List<GymRating> findByGymId(@Param("gymId") Long gymId);

    /** US-34 — public listings only ever show VISIBLE reviews. */
    @Query("""
            SELECT r FROM GymRating r
            WHERE r.gym.id = :gymId AND r.moderationStatus = 'VISIBLE'
            ORDER BY r.createdAt DESC
            """)
    List<GymRating> findVisibleByGymId(@Param("gymId") Long gymId);

    @Query("SELECT r FROM GymRating r WHERE r.moderationStatus = 'PENDING' ORDER BY r.createdAt DESC")
    List<GymRating> findPending();

    /** One written review per client per gym — see the CoachRating equivalent. */
    @Query("""
            SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END FROM GymRating r
            WHERE r.client.id = :clientId AND r.gym.id = :gymId
              AND r.reviewText IS NOT NULL AND TRIM(r.reviewText) <> ''
            """)
    boolean hasWrittenReview(@Param("clientId") Long clientId, @Param("gymId") Long gymId);

    @Query("SELECT AVG(r.stars) FROM GymRating r WHERE r.gym.id = :gymId")
    Double averageStarsForGym(@Param("gymId") Long gymId);

    @Query("SELECT COUNT(r) FROM GymRating r WHERE r.gym.id = :gymId")
    long countForGym(@Param("gymId") Long gymId);

    @Query("SELECT COALESCE(SUM(r.stars), 0) FROM GymRating r WHERE r.gym.id = :gymId")
    long sumStarsForGym(@Param("gymId") Long gymId);
}
