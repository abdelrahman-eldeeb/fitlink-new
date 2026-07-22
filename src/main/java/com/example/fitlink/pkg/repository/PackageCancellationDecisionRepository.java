package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.PackageCancellationDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PackageCancellationDecisionRepository extends JpaRepository<PackageCancellationDecision, Long> {

    @Query("SELECT d FROM PackageCancellationDecision d WHERE d.booking.id = :bookingId")
    Optional<PackageCancellationDecision> findByBookingId(@Param("bookingId") Long bookingId);

    @Query("SELECT d FROM PackageCancellationDecision d WHERE d.coach.id = :coachId AND d.decision IS NULL ORDER BY d.createdAt DESC")
    List<PackageCancellationDecision> findPendingByCoachId(@Param("coachId") Long coachId);
}
