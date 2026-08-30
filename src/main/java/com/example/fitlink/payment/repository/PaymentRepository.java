package com.example.fitlink.payment.repository;

import com.example.fitlink.payment.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("SELECT p FROM Payment p WHERE p.booking.id = :bookingId")
    Optional<Payment> findByBookingId(@Param("bookingId") Long bookingId);

    /** US-29a — a coach's direct (non-package/membership) session earnings. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.id = :coachId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    /** US-30a — a gym's cut of its affiliated coaches' direct session payments. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedByGymIdSince(@Param("gymId") Long gymId, @Param("since") LocalDateTime since);

    @Query("SELECT p FROM Payment p WHERE p.clientPackage.id = :clientPackageId")
    Optional<Payment> findByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    /** The coach's side of their package sales — the full price when they're
     *  independent, their agreed share of it when they're affiliated. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.clientPackage.coach.id = :coachId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedPackagePaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                             @Param("since") LocalDateTime since);

    /** A gym's cut of its affiliated coaches' package sales. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.clientPackage.coach.affiliatedGym.id = :gymId
              AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedPackagePaymentsByGymIdSince(@Param("gymId") Long gymId,
                                                           @Param("since") LocalDateTime since);

    @Query("SELECT p FROM Payment p WHERE p.classRegistration.id = :registrationId")
    Optional<Payment> findByClassRegistrationId(@Param("registrationId") Long registrationId);

    /** What a coach is owed for the classes they were staffed onto. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.classRegistration.classSchedule.coachProfile.id = :coachId
              AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedClassPaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                           @Param("since") LocalDateTime since);

    /** A gym's own share of its classes — everything not owed to the coach. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.classRegistration.classSchedule.gym.id = :gymId
              AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedClassPaymentsByGymIdSince(@Param("gymId") Long gymId,
                                                         @Param("since") LocalDateTime since);

    /** US-32a — platform-wide. Package and class payments are excluded because
     *  the same report counts that revenue straight off client_packages and
     *  class_registrations; including them here would bill each one twice. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.status = 'COMPLETED' AND p.paidAt >= :since
              AND p.purpose NOT IN ('PACKAGE', 'CLASS')
            """)
    List<Payment> findCompletedSince(@Param("since") LocalDateTime since);

    /** How many payments are still waiting on a scan. The escrow balance is one
     *  number; this is what it is made of — so the two have to be made of the
     *  same rows. A refunded payment contributes nothing to the balance (the
     *  refund returned it) and can never be scanned either, because
     *  releaseHeldPayment refuses a non-COMPLETED row. Counting it anyway is
     *  what makes the dashboard report a stuck payment that does not exist. */
    @Query("SELECT COUNT(p) FROM Payment p WHERE p.settlementStatus = :status AND p.status = 'COMPLETED'")
    long countBySettlementStatus(
            @Param("status") com.example.fitlink.payment.model.SettlementStatus status);
}
