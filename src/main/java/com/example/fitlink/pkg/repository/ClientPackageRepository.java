package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.ClientPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClientPackageRepository extends JpaRepository<ClientPackage, Long> {

    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientId(@Param("clientId") Long clientId);

    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId AND p.coach.id = :coachId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientIdAndCoachId(@Param("clientId") Long clientId, @Param("coachId") Long coachId);
}
