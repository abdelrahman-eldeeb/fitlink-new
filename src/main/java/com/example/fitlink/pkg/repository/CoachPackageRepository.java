package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.CoachPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoachPackageRepository extends JpaRepository<CoachPackage, Long> {

    @Query("SELECT p FROM CoachPackage p WHERE p.coach.id = :coachId ORDER BY p.createdAt DESC")
    List<CoachPackage> findByCoachId(@Param("coachId") Long coachId);

    @Query("SELECT p FROM CoachPackage p WHERE p.coach.id = :coachId AND p.isActive = true ORDER BY p.createdAt DESC")
    List<CoachPackage> findActiveByCoachId(@Param("coachId") Long coachId);

    /** Gym-use packages — always in-person, placed by the gym on behalf of its
     *  affiliated coaches. BOTH never appears here: it is independent-coach
     *  only, so no package of a gym's coach can carry it. */
    @Query("SELECT p FROM CoachPackage p WHERE p.coach.affiliatedGym.id = :gymId "
            + "AND p.deliveryMode = com.example.fitlink.pkg.model.PackageDelivery.IN_PERSON "
            + "AND p.isActive = true ORDER BY p.createdAt DESC")
    List<CoachPackage> findActiveInPersonByGymId(@Param("gymId") Long gymId);
}
