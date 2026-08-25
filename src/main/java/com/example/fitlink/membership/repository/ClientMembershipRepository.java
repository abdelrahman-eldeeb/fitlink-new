package com.example.fitlink.membership.repository;

import com.example.fitlink.membership.model.ClientMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ClientMembershipRepository extends JpaRepository<ClientMembership, Long> {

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
}
