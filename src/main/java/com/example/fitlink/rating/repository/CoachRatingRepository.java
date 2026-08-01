package com.example.fitlink.rating.repository;

import com.example.fitlink.rating.model.CoachRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CoachRatingRepository extends JpaRepository<CoachRating, Long> {

    @Query("SELECT r FROM CoachRating r WHERE r.booking.id = :bookingId")
    Optional<CoachRating> findByBookingId(@Param("bookingId") Long bookingId);

    /** US-57c — the class-sourced counterpart of findByBookingId. */
    @Query("SELECT r FROM CoachRating r WHERE r.classRegistration.id = :classRegistrationId")
    Optional<CoachRating> findByClassRegistrationId(@Param("classRegistrationId") Long classRegistrationId);

    @Query("SELECT r FROM CoachRating r WHERE r.coach.id = :coachId ORDER BY r.createdAt DESC")
    List<CoachRating> findByCoachId(@Param("coachId") Long coachId);

    /** US-34 — public listings only ever show VISIBLE reviews. */
    @Query("""
            SELECT r FROM CoachRating r
            WHERE r.coach.id = :coachId AND r.moderationStatus = 'VISIBLE'
            ORDER BY r.createdAt DESC
            """)
    List<CoachRating> findVisibleByCoachId(@Param("coachId") Long coachId);

    @Query("SELECT r FROM CoachRating r WHERE r.moderationStatus = 'PENDING' ORDER BY r.createdAt DESC")
    List<CoachRating> findPending();

    /** One written review per client per coach — stars stay per-session, but the
     *  prose is capped so a single client can't stack reviews on one coach. */
    @Query("""
            SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END FROM CoachRating r
            WHERE r.client.id = :clientId AND r.coach.id = :coachId
              AND r.reviewText IS NOT NULL AND TRIM(r.reviewText) <> ''
            """)
    boolean hasWrittenReview(@Param("clientId") Long clientId, @Param("coachId") Long coachId);

    @Query("SELECT AVG(r.stars) FROM CoachRating r WHERE r.coach.id = :coachId")
    Double averageStarsForCoach(@Param("coachId") Long coachId);

    @Query("SELECT COUNT(r) FROM CoachRating r WHERE r.coach.id = :coachId")
    long countForCoach(@Param("coachId") Long coachId);

    @Query("SELECT COALESCE(SUM(r.stars), 0) FROM CoachRating r WHERE r.coach.id = :coachId")
    long sumStarsForCoach(@Param("coachId") Long coachId);

    /** US-13b extension — session ratings from a gym's affiliated coaches count toward the gym too. */
    @Query("SELECT COALESCE(SUM(r.stars), 0) FROM CoachRating r WHERE r.coach.affiliatedGym.id = :gymId")
    long sumStarsForGymAffiliatedCoaches(@Param("gymId") Long gymId);

    @Query("SELECT COUNT(r) FROM CoachRating r WHERE r.coach.affiliatedGym.id = :gymId")
    long countForGymAffiliatedCoaches(@Param("gymId") Long gymId);
}
