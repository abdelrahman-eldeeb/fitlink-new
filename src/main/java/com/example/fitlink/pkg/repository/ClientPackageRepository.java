package com.example.fitlink.pkg.repository;

import com.example.fitlink.pkg.model.ClientPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ClientPackageRepository extends JpaRepository<ClientPackage, Long>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<ClientPackage> {

    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientId(@Param("clientId") Long clientId);

    /** US-29a/US-32a — package sales in a reporting window. */
    @Query("SELECT p FROM ClientPackage p WHERE p.coach.id = :coachId AND p.purchasedAt >= :since")
    List<ClientPackage> findByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    @Query("SELECT p FROM ClientPackage p WHERE p.purchasedAt >= :since")
    List<ClientPackage> findAllSince(@Param("since") LocalDateTime since);

    /** Guards deletion: a package someone has bought can't be removed from under them. */
    @Query("SELECT COUNT(p) FROM ClientPackage p WHERE p.coachPackage.id = :coachPackageId")
    long countByCoachPackageId(@Param("coachPackageId") Long coachPackageId);

    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId AND p.coach.id = :coachId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientIdAndCoachId(@Param("clientId") Long clientId, @Param("coachId") Long coachId);

    @Query("SELECT p FROM ClientPackage p WHERE p.coach.affiliatedGym.id = :gymId "
            + "AND p.coachAssignmentPending = true ORDER BY p.purchasedAt")
    List<ClientPackage> findPendingAssignmentByGymId(@Param("gymId") Long gymId);

    @Query("SELECT p FROM ClientPackage p WHERE p.coach.id = :coachId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByCoachId(@Param("coachId") Long coachId);

    /** Cash purchases from this coach awaiting their confirmation of receipt. */
    @Query("SELECT p FROM ClientPackage p WHERE p.coach.id = :coachId "
            + "AND p.paymentConfirmationStatus = 'PENDING' ORDER BY p.purchasedAt")
    List<ClientPackage> findPendingPaymentByCoachId(@Param("coachId") Long coachId);

    /** Same, for every coach at a gym — the gym settles cash for its own coaches. */
    @Query("SELECT p FROM ClientPackage p WHERE p.coach.affiliatedGym.id = :gymId "
            + "AND p.paymentConfirmationStatus = 'PENDING' ORDER BY p.purchasedAt")
    List<ClientPackage> findPendingPaymentByGymId(@Param("gymId") Long gymId);

    /** Cash purchases left unconfirmed past the cutoff — swept to REJECTED. */
    @Query("SELECT p FROM ClientPackage p WHERE p.paymentConfirmationStatus = 'PENDING' "
            + "AND p.purchasedAt < :cutoff")
    List<ClientPackage> findPendingPaymentBefore(@Param("cutoff") LocalDateTime cutoff);

    /** One purchase per gym: every package this client holds with any coach at
     *  that gym, so buying a second is blocked while one is still live. */
    @Query("SELECT p FROM ClientPackage p WHERE p.client.id = :clientId "
            + "AND p.coach.affiliatedGym.id = :gymId ORDER BY p.purchasedAt DESC")
    List<ClientPackage> findByClientIdAndGymId(@Param("clientId") Long clientId, @Param("gymId") Long gymId);
}
