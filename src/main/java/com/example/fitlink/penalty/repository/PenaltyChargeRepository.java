package com.example.fitlink.penalty.repository;

import com.example.fitlink.penalty.model.PenaltyCharge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PenaltyChargeRepository extends JpaRepository<PenaltyCharge, Long> {

    @Query("SELECT p FROM PenaltyCharge p WHERE p.client.id = :clientId AND p.paid = false")
    List<PenaltyCharge> findByClientIdAndPaidFalse(@Param("clientId") Long clientId);

    @Query("SELECT p FROM PenaltyCharge p WHERE p.client.id = :clientId ORDER BY p.createdAt DESC")
    List<PenaltyCharge> findByClientId(@Param("clientId") Long clientId);

    /** US-30a/US-32a — collected (paid) penalty receipts in a reporting window. */
    @Query("SELECT p FROM PenaltyCharge p WHERE p.gym.id = :gymId AND p.paid = true AND p.paidAt >= :since")
    List<PenaltyCharge> findPaidByGymIdSince(@Param("gymId") Long gymId, @Param("since") LocalDateTime since);

    /** US-62b — a gym's own penalty history (owed as payer, not received as attribution). */
    @Query("SELECT p FROM PenaltyCharge p WHERE p.gym.id = :gymId AND p.payerType = 'GYM' ORDER BY p.createdAt DESC")
    List<PenaltyCharge> findByGymIdAsPayer(@Param("gymId") Long gymId);

    /** US-58a — a coach's own penalty history (owed as payer, not attribution on client charges). */
    @Query("SELECT p FROM PenaltyCharge p WHERE p.coach.id = :coachId AND p.payerType = 'COACH' ORDER BY p.createdAt DESC")
    List<PenaltyCharge> findByCoachIdAsPayer(@Param("coachId") Long coachId);

    /** Late-cancellation fees credited TO this coach as compensation — the
     *  attribution side of a CLIENT charge, the mirror of findByCoachIdAsPayer. */
    @Query("SELECT p FROM PenaltyCharge p WHERE p.coach.id = :coachId AND p.payerType = 'CLIENT' ORDER BY p.createdAt DESC")
    List<PenaltyCharge> findByCoachIdAsBeneficiary(@Param("coachId") Long coachId);

    /** Same, for a gym compensated after a late class-registration cancellation. */
    @Query("SELECT p FROM PenaltyCharge p WHERE p.gym.id = :gymId AND p.payerType = 'CLIENT' ORDER BY p.createdAt DESC")
    List<PenaltyCharge> findByGymIdAsBeneficiary(@Param("gymId") Long gymId);

    @Query("SELECT p FROM PenaltyCharge p WHERE p.paid = true AND p.paidAt >= :since")
    List<PenaltyCharge> findAllPaidSince(@Param("since") LocalDateTime since);

    /** A coach's own unpaid penalties. Scoped by payerType because coach.id also
     *  appears on CLIENT-payer charges, where the coach is the one compensated —
     *  settling those would wipe money owed *to* them. */
    @Query("SELECT p FROM PenaltyCharge p WHERE p.coach.id = :coachId "
            + "AND p.payerType = 'COACH' AND p.paid = false")
    List<PenaltyCharge> findByCoachIdAndPaidFalse(@Param("coachId") Long coachId);

    @Query("SELECT p FROM PenaltyCharge p WHERE p.gym.id = :gymId "
            + "AND p.payerType = 'GYM' AND p.paid = false")
    List<PenaltyCharge> findByGymIdAndPaidFalse(@Param("gymId") Long gymId);
}
