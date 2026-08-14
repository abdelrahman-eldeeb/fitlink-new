package com.example.fitlink.rating.repository;

import com.example.fitlink.rating.model.PackageRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PackageRatingRepository extends JpaRepository<PackageRating, Long> {

    @Query("SELECT r FROM PackageRating r WHERE r.clientPackage.id = :clientPackageId")
    Optional<PackageRating> findByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    @Query("SELECT r FROM PackageRating r WHERE r.coach.id = :coachId ORDER BY r.createdAt DESC")
    List<PackageRating> findByCoachId(@Param("coachId") Long coachId);

    /** This client's own package ratings as (clientPackageId, stars) pairs. */
    @Query("SELECT r.clientPackage.id, r.stars FROM PackageRating r WHERE r.client.id = :clientId")
    List<Object[]> findPackageStarsForClient(@Param("clientId") Long clientId);

    /** US-34 — public listings only ever show VISIBLE reviews. */
    @Query("""
            SELECT r FROM PackageRating r
            WHERE r.coach.id = :coachId AND r.moderationStatus = 'VISIBLE'
            ORDER BY r.createdAt DESC
            """)
    List<PackageRating> findVisibleByCoachId(@Param("coachId") Long coachId);

    @Query("SELECT r FROM PackageRating r WHERE r.moderationStatus = 'PENDING' ORDER BY r.createdAt DESC")
    List<PackageRating> findPending();

    @Query("SELECT COALESCE(SUM(r.stars), 0) FROM PackageRating r WHERE r.coach.id = :coachId")
    long sumStarsForCoach(@Param("coachId") Long coachId);

    @Query("SELECT COUNT(r) FROM PackageRating r WHERE r.coach.id = :coachId")
    long countForCoach(@Param("coachId") Long coachId);

    @Query("SELECT COALESCE(SUM(r.stars), 0) FROM PackageRating r WHERE r.coach.affiliatedGym.id = :gymId")
    long sumStarsForGymAffiliatedCoaches(@Param("gymId") Long gymId);

    @Query("SELECT COUNT(r) FROM PackageRating r WHERE r.coach.affiliatedGym.id = :gymId")
    long countForGymAffiliatedCoaches(@Param("gymId") Long gymId);
}
