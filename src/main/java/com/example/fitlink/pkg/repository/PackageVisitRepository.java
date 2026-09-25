package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.PackageVisit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PackageVisitRepository extends JpaRepository<PackageVisit, Long> {

    /** Walk-ins still holding a session: ATTENDED on a session-count package. */
    @Query("""
            SELECT COUNT(v) FROM PackageVisit v
            WHERE v.clientPackage.id = :clientPackageId AND v.status = 'ATTENDED'
              AND v.clientPackage.sessionsRemaining IS NOT NULL
            """)
    long countPendingByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    /** The coach's "Visits to complete": session-count walk-ins, oldest first. */
    @Query("""
            SELECT v FROM PackageVisit v JOIN FETCH v.clientPackage cp JOIN FETCH cp.client c JOIN FETCH c.user
            JOIN FETCH cp.coachPackage
            WHERE v.coach.id = :coachProfileId AND v.status = 'ATTENDED' AND cp.sessionsRemaining IS NOT NULL
            ORDER BY v.attendedAt
            """)
    List<PackageVisit> findPendingForCoach(@Param("coachProfileId") Long coachProfileId);

    List<PackageVisit> findByClientPackageIdOrderByAttendedAtDesc(Long clientPackageId);

    /** Locked, so a second tap of Complete waits for the first and then finds
     *  the visit COMPLETED: one session taken, never two. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM PackageVisit v WHERE v.id = :id")
    java.util.Optional<PackageVisit> findByIdForUpdate(@Param("id") Long visitId);
}
