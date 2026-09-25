package com.example.fitlink.admin.repository;

import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DisputeRepository extends JpaRepository<Dispute, Long> {

    /** Held to commit by redeem, so two taps of Redeem queue and the second
     *  sees the first's {@code redeemed = true} rather than paying again. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT d FROM Dispute d WHERE d.id = :id")
    java.util.Optional<Dispute> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    /** Used by DisputeServiceImpl.listOpen() */
    List<Dispute> findByStatus(DisputeStatus status);

    /** Session booking disputes */
    @Query("SELECT d FROM Dispute d WHERE d.booking.id = :bookingId")
    Optional<Dispute> findByBookingId(@Param("bookingId") Long bookingId);

    /** Gym class registration disputes */
    @Query("SELECT d FROM Dispute d WHERE d.classRegistration.id = :classRegId")
    Optional<Dispute> findByClassRegistrationId(@Param("classRegId") Long classRegId);

    /** Coach package disputes */
    @Query("SELECT d FROM Dispute d WHERE d.clientPackage.id = :clientPackageId")
    Optional<Dispute> findByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    /** Gym membership disputes */
    @Query("SELECT d FROM Dispute d WHERE d.clientMembership.id = :clientMembershipId")
    Optional<Dispute> findByClientMembershipId(@Param("clientMembershipId") Long clientMembershipId);

    /** Refunds granted on one gym's memberships — revenue nets them out, since
     *  a membership has no payment row whose split a refund could reduce. */
    @Query("SELECT d FROM Dispute d WHERE d.clientMembership.gym.id = :gymId AND d.refundIssued = true")
    List<Dispute> findMembershipRefundsByGymId(@Param("gymId") Long gymId);

    /**
     * Everything one user has reported, newest first — the client's own
     * "Reported sessions" screen.
     *
     * <p>Keyed on raisedBy rather than on the client profile behind the target,
     * because that is who is owed an answer. The four target types are all
     * returned together: a client thinks in terms of "the things I reported",
     * not in terms of which of four tables the subject happened to live in.
     */
    @Query("SELECT d FROM Dispute d WHERE d.raisedBy.id = :userId ORDER BY d.id DESC")
    List<Dispute> findByRaisedByUserId(@Param("userId") Long userId);
}
