package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.ClientPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ClientPackageRepository extends JpaRepository<ClientPackage, Long> {

    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientId(@Param("clientId") Long clientId);

    /** US-29a/US-32a — package sales in a reporting window. */
    @Query("SELECT p FROM ClientPackage p WHERE p.coach.id = :coachId AND p.purchasedAt >= :since")
    List<ClientPackage> findByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    @Query("SELECT p FROM ClientPackage p WHERE p.purchasedAt >= :since")
    List<ClientPackage> findAllSince(@Param("since") LocalDateTime since);

    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId AND p.coach.id = :coachId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientIdAndCoachId(@Param("clientId") Long clientId, @Param("coachId") Long coachId);

    @Query("SELECT p FROM ClientPackage p WHERE p.coach.affiliatedGym.id = :gymId "
            + "AND p.coachAssignmentPending = true ORDER BY p.purchasedAt")
    List<ClientPackage> findPendingAssignmentByGymId(@Param("gymId") Long gymId);

    @Query("SELECT p FROM ClientPackage p WHERE p.coach.id = :coachId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByCoachId(@Param("coachId") Long coachId);
}
