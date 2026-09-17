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

    /**
     * Claim a held payment for release, atomically.
     *
     * <p>Returns 1 to the caller that won and 0 to every other, because the
     * {@code settlementStatus = HELD} predicate is evaluated by the database
     * inside the same statement that does the write. Nobody else can observe
     * HELD in between.
     *
     * <p>This exists because the obvious version of the guard is a race.
     * {@code releaseHeldPayment} used to read the status, decide, and then
     * write — and two requests arriving together both read HELD, both decided
     * to release, and both credited the coach. A concurrency test caught it
     * paying out 400.00 against a 200.00 payment. It is not hypothetical: each
     * request runs in its own transaction, the row carries no {@code @Version},
     * nothing locked it, and a QR scan can genuinely be retried or duplicated.
     *
     * <p>A conditional UPDATE rather than a pessimistic lock because it is one
     * round trip, it cannot deadlock against the platform-account lock taken
     * moments later, and "did I win?" is exactly the question the caller has.
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            UPDATE Payment p
               SET p.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.RELEASED,
                   p.releasedAt = :now
             WHERE p.id = :id
               AND p.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.HELD
               AND p.status = com.example.fitlink.payment.model.PaymentStatus.COMPLETED
            """)
    int claimForRelease(@Param("id") Long id, @Param("now") LocalDateTime now);

    /**
     * The three refund finders, but taking a row lock first.
     *
     * <p>A refund is a read-modify-write over {@code coachPayoutAmount} and
     * {@code gymPayoutAmount}: it reads what is left, works out a share, and
     * writes the remainder back. Two of those running together each read the
     * same "what is left" and each write their own remainder, so one overwrites
     * the other and the client is refunded twice out of one payment. A
     * concurrency test drove two 50% refunds at one payment and got 410.00 back
     * against a 200.00 charge.
     *
     * <p>A conditional UPDATE cannot express this the way it can for release —
     * the new column values depend on the old ones and on a percentage — so
     * these serialise the readers instead. The lock is held for the rest of the
     * transaction, which is the few statements that follow.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.booking.id = :bookingId")
    Optional<Payment> findByBookingIdForUpdate(@Param("bookingId") Long bookingId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.clientPackage.id = :clientPackageId")
    Optional<Payment> findByClientPackageIdForUpdate(@Param("clientPackageId") Long clientPackageId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.classRegistration.id = :registrationId")
    Optional<Payment> findByClassRegistrationIdForUpdate(@Param("registrationId") Long registrationId);

    /** A coach's direct session sales, held or not — admin's Top Performers ranking.
     *  Earnings use findCreditedSessionPaymentsByCoachIdSince. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.id = :coachId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedByCoachIdSince(@Param("coachId") Long coachId, @Param("since") LocalDateTime since);

    /** A gym's cut of its affiliated coaches' session sales, held or not — Top
     *  Performers. Revenue uses findCreditedSessionPaymentsByGymIdSince. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED' AND p.paidAt >= :since
            """)
    List<Payment> findCompletedByGymIdSince(@Param("gymId") Long gymId, @Param("since") LocalDateTime since);

    @Query("SELECT p FROM Payment p WHERE p.clientPackage.id = :clientPackageId")
    Optional<Payment> findByClientPackageId(@Param("clientPackageId") Long clientPackageId);

    @Query("SELECT p FROM Payment p WHERE p.classRegistration.id = :registrationId")
    Optional<Payment> findByClassRegistrationId(@Param("registrationId") Long registrationId);
    // ── earnings and revenue: money that reached the earner's credit ────────
    //
    // A card or credit payment is HELD in admin credit until admin sends it
    // (QrPayoutService), and only then is it the coach's or gym's (owner
    // decision 2026-09-17). So these leave HELD rows out and date a row by when
    // it arrived — released_at, or paid_at for money that never waited (cash,
    // and payments settled before holding existed, which have no released_at).
    // The waiting money is shown on its own, by QrPayoutService.waitingFor….

    /** US-29a — a coach's direct (non-package) session earnings. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.id = :coachId AND p.status = 'COMPLETED'
              AND p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD
              AND COALESCE(p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedSessionPaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                            @Param("since") LocalDateTime since);

    /** The coach's side of their package sales — the full price when they're
     *  independent, their agreed share of it when they're affiliated. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.clientPackage.coach.id = :coachId AND p.status = 'COMPLETED'
              AND p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD
              AND COALESCE(p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedPackagePaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                            @Param("since") LocalDateTime since);

    /** What a coach is owed for the classes they were staffed onto. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.classRegistration.classSchedule.coachProfile.id = :coachId AND p.status = 'COMPLETED'
              AND p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD
              AND COALESCE(p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedClassPaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                          @Param("since") LocalDateTime since);

    /** US-30a — a gym's cut of its affiliated coaches' direct session payments. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED'
              AND p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD
              AND COALESCE(p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedSessionPaymentsByGymIdSince(@Param("gymId") Long gymId,
                                                          @Param("since") LocalDateTime since);

    /** A gym's cut of its affiliated coaches' package sales. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.clientPackage.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED'
              AND p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD
              AND COALESCE(p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedPackagePaymentsByGymIdSince(@Param("gymId") Long gymId,
                                                          @Param("since") LocalDateTime since);

    /** A gym's own share of its classes — everything not owed to the coach. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.classRegistration.classSchedule.gym.id = :gymId AND p.status = 'COMPLETED'
              AND p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD
              AND COALESCE(p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedClassPaymentsByGymIdSince(@Param("gymId") Long gymId,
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

    /** Card and credit money sitting in admin credit, oldest first — the admin
     *  payout queue. A refunded row is not held for anyone, so it is excluded. */
    @Query("SELECT p FROM Payment p WHERE p.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.HELD "
            + "AND p.status = com.example.fitlink.payment.model.PaymentStatus.COMPLETED ORDER BY p.paidAt")
    List<Payment> findHeldCompleted();

    /** The payout queue narrowed to one coach — the rows whose split
     *  QrPayoutService would credit to them: their own sessions and packages,
     *  and classes they are staffed onto. Every join is LEFT: a payment has only
     *  one of the three sources, and an inner join on any of them drops the
     *  other two. */
    @Query("""
            SELECT p FROM Payment p
            LEFT JOIN p.booking b             LEFT JOIN b.coach bc
            LEFT JOIN p.classRegistration r   LEFT JOIN r.classSchedule s  LEFT JOIN s.coachProfile sc
            LEFT JOIN p.clientPackage cp      LEFT JOIN cp.coach pc
            WHERE p.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.HELD
              AND p.status = com.example.fitlink.payment.model.PaymentStatus.COMPLETED
              AND (bc.id = :coachId OR sc.id = :coachId OR pc.id = :coachId)
            ORDER BY p.paidAt
            """)
    List<Payment> findHeldCompletedForCoach(@Param("coachId") Long coachId);

    /** The same for a gym: its own classes, plus sessions and packages of the
     *  coaches affiliated to it — the gym QrPayoutService pays a coach-led
     *  split's gym share to. */
    @Query("""
            SELECT p FROM Payment p
            LEFT JOIN p.booking b             LEFT JOIN b.coach bc          LEFT JOIN bc.affiliatedGym bg
            LEFT JOIN p.classRegistration r   LEFT JOIN r.classSchedule s   LEFT JOIN s.gym sg
            LEFT JOIN p.clientPackage cp      LEFT JOIN cp.coach pc         LEFT JOIN pc.affiliatedGym pg
            WHERE p.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.HELD
              AND p.status = com.example.fitlink.payment.model.PaymentStatus.COMPLETED
              AND (bg.id = :gymId OR sg.id = :gymId OR pg.id = :gymId)
            ORDER BY p.paidAt
            """)
    List<Payment> findHeldCompletedForGym(@Param("gymId") Long gymId);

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
