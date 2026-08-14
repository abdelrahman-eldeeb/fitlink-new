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

    @Query("SELECT r FROM GymRating r WHERE r.clientMembership.id = :clientMembershipId")
    Optional<GymRating> findByClientMembershipId(@Param("clientMembershipId") Long clientMembershipId);

    @Query("SELECT r FROM GymRating r WHERE r.gym.id = :gymId ORDER BY r.createdAt DESC")
    List<GymRating> findByGymId(@Param("gymId") Long gymId);

    /** This client's own class ratings as (classRegistrationId, stars) pairs. */
    @Query("""
            SELECT r.classRegistration.id, r.stars FROM GymRating r
            WHERE r.client.id = :clientId AND r.classRegistration IS NOT NULL
            """)
    List<Object[]> findClassStarsForClient(@Param("clientId") Long clientId);

    /** And their membership ratings, as (clientMembershipId, stars) pairs. */
    @Query("""
            SELECT r.clientMembership.id, r.stars FROM GymRating r
            WHERE r.client.id = :clientId AND r.clientMembership IS NOT NULL
            """)
    List<Object[]> findMembershipStarsForClient(@Param("clientId") Long clientId);

    /** US-34 — public listings only ever show VISIBLE reviews. */
    @Query("""
            SELECT r FROM GymRating r
            WHERE r.gym.id = :gymId AND r.moderationStatus = 'VISIBLE'
            ORDER BY r.createdAt DESC
            """)
    List<GymRating> findVisibleByGymId(@Param("gymId") Long gymId);

    @Query("SELECT r FROM GymRating r WHERE r.moderationStatus = 'PENDING' ORDER BY r.createdAt DESC")
    List<GymRating> findPending();

    /** The gym counterpart of findReviewedCoachIdsForClient. Membership-sourced
     *  rows count the same as class ones — both land in this table, so both
     *  spend the client's one written review on that gym. */
    @Query("""
            SELECT DISTINCT r.gym.id FROM GymRating r
            WHERE r.client.id = :clientId
              AND r.reviewText IS NOT NULL AND TRIM(r.reviewText) <> ''
            """)
    List<Long> findReviewedGymIdsForClient(@Param("clientId") Long clientId);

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
