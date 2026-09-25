package com.example.fitlink.membership.repository;

import com.example.fitlink.membership.model.ClientMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ClientMembershipRepository extends JpaRepository<ClientMembership, Long>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<ClientMembership> {

    @Query("SELECT m FROM ClientMembership m WHERE m.client.id = :clientId ORDER BY m.purchasedAt DESC")
    List<ClientMembership> findByClientId(@Param("clientId") Long clientId);

    @Query("SELECT m FROM ClientMembership m WHERE m.gym.id = :gymId ORDER BY m.purchasedAt DESC")
    List<ClientMembership> findByGymId(@Param("gymId") Long gymId);

    /** Cash memberships awaiting the gym's confirmation that they were paid. */
    @Query("SELECT m FROM ClientMembership m WHERE m.gym.id = :gymId "
            + "AND m.paymentConfirmationStatus = 'PENDING' ORDER BY m.purchasedAt")
    List<ClientMembership> findPendingPaymentByGymId(@Param("gymId") Long gymId);

    /** Cash purchases left unconfirmed past the cutoff — swept to REJECTED. */
    @Query("SELECT m FROM ClientMembership m WHERE m.paymentConfirmationStatus = 'PENDING' "
            + "AND m.purchasedAt < :cutoff")
    List<ClientMembership> findPendingPaymentBefore(@Param("cutoff") LocalDateTime cutoff);

    /** Guards deletion: a tier someone has bought can't be removed from under them. */
    @Query("SELECT COUNT(m) FROM ClientMembership m WHERE m.membershipTier.id = :tierId")
    long countByMembershipTierId(@Param("tierId") Long tierId);

    @Query("SELECT m FROM ClientMembership m WHERE m.client.id = :clientId AND m.gym.id = :gymId")
    List<ClientMembership> findByClientIdAndGymId(@Param("clientId") Long clientId, @Param("gymId") Long gymId);

    /** Memberships whose fee is still held pending a first entry scan. */
    @org.springframework.data.jpa.repository.Query(
            "SELECT COUNT(m) FROM ClientMembership m WHERE m.settlementStatus = :status")
    long countBySettlementStatus(
            @org.springframework.data.repository.query.Param("status")
            com.example.fitlink.payment.model.SettlementStatus status);

    @Query("SELECT m FROM ClientMembership m WHERE m.settlementStatus = "
            + "com.example.fitlink.payment.model.SettlementStatus.HELD ORDER BY m.purchasedAt")
    List<ClientMembership> findHeld();

    @Query("SELECT m FROM ClientMembership m WHERE m.gym.id = :gymId AND m.settlementStatus = "
            + "com.example.fitlink.payment.model.SettlementStatus.HELD ORDER BY m.purchasedAt")
    List<ClientMembership> findHeldByGymId(@Param("gymId") Long gymId);

    /**
     * Takes a held membership fee for payout: 1 to the one caller that wins, 0
     * to everyone else. The HELD predicate is evaluated inside the write — the
     * same guard as PaymentRepository.claimForRelease, for the same reason: two
     * admins pressing Send at once must not pay the gym twice.
     */
    // flush, but no clear: the caller goes on to credit the gym, and
    // EarningsCreditService refreshes that gym entity — clearing the context
    // here detached it ("Entity not managed"), which QrPayoutIT caught.
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("""
            UPDATE ClientMembership m
               SET m.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.RELEASED,
                   m.releasedAt = :now
             WHERE m.id = :id
               AND m.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.HELD
               AND m.payoutHeldAt IS NULL
            """)
    int claimForRelease(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** A membership, locked for the rest of the transaction — admin's Send,
     *  hold and Send to client take it first, so each decides on the fee as it
     *  is, not as it was before another of them committed (phase_bt). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM ClientMembership m WHERE m.id = :id")
    java.util.Optional<ClientMembership> findByIdForUpdate(@Param("id") Long id);
}
