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
               AND p.coachReleasedAt IS NULL AND p.gymReleasedAt IS NULL
               AND p.coachPayoutHeldAt IS NULL AND p.gymPayoutHeldAt IS NULL
            """)
    int claimForRelease(@Param("id") Long id, @Param("now") LocalDateTime now);

    /**
     * Claim just the coach's share of a held payment — the gym's is waiting
     * (its gym is suspended) or already went (owner decision 2026-09-19). The
     * same one-caller-wins guard as claimForRelease, per share: the predicate
     * {@code coach_released_at IS NULL} is decided in the statement that sets
     * it. If the gym has nothing left waiting, this is the last share and the
     * payment becomes RELEASED in the same statement, so there is no moment
     * where both shares are out and the payment still says HELD. Native because
     * the CASE reads the other share's column as the row is updated.
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
            UPDATE payments
               SET coach_released_at = :now,
                   settlement_status = CASE WHEN COALESCE(gym_payout_amount, 0) = 0 OR gym_released_at IS NOT NULL
                                            THEN 'RELEASED' ELSE settlement_status END,
                   released_at       = CASE WHEN COALESCE(gym_payout_amount, 0) = 0 OR gym_released_at IS NOT NULL
                                            THEN :now ELSE released_at END
             WHERE id = :id AND settlement_status = 'HELD' AND status = 'COMPLETED'
               AND coach_released_at IS NULL AND coach_payout_held_at IS NULL
            """, nativeQuery = true)
    int claimCoachShareForRelease(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** The gym's share on its own — the mirror of claimCoachShareForRelease. */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
            UPDATE payments
               SET gym_released_at   = :now,
                   settlement_status = CASE WHEN COALESCE(coach_payout_amount, 0) = 0 OR coach_released_at IS NOT NULL
                                            THEN 'RELEASED' ELSE settlement_status END,
                   released_at       = CASE WHEN COALESCE(coach_payout_amount, 0) = 0 OR coach_released_at IS NOT NULL
                                            THEN :now ELSE released_at END
             WHERE id = :id AND settlement_status = 'HELD' AND status = 'COMPLETED'
               AND gym_released_at IS NULL AND gym_payout_held_at IS NULL
            """, nativeQuery = true)
    int claimGymShareForRelease(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** A payment, locked for the rest of the transaction — admin's Send takes
     *  it first, so it decides and pays on the row as it is, not as it was
     *  before a refund that committed a moment earlier. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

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
    //
    // Per share (phase_ba): a payment still HELD can have one side's share
    // already sent on its own, while the other side is suspended. The coach
    // queries count the coach's share once coach_released_at is set, dated by
    // it; the gym queries the same with gym_released_at.

    /** US-29a — a coach's direct (non-package) session earnings. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.id = :coachId AND p.status = 'COMPLETED'
              AND (p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD OR p.coachReleasedAt IS NOT NULL)
              AND COALESCE(p.coachReleasedAt, p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedSessionPaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                            @Param("since") LocalDateTime since);

    /** The coach's side of their package sales — the full price when they're
     *  independent, their agreed share of it when they're affiliated. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.clientPackage.coach.id = :coachId AND p.status = 'COMPLETED'
              AND (p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD OR p.coachReleasedAt IS NOT NULL)
              AND COALESCE(p.coachReleasedAt, p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedPackagePaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                            @Param("since") LocalDateTime since);

    /** What a coach is owed for the classes they were staffed onto. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.classRegistration.classSchedule.coachProfile.id = :coachId AND p.status = 'COMPLETED'
              AND (p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD OR p.coachReleasedAt IS NOT NULL)
              AND COALESCE(p.coachReleasedAt, p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedClassPaymentsByCoachIdSince(@Param("coachId") Long coachId,
                                                          @Param("since") LocalDateTime since);

    /** US-30a — a gym's cut of its affiliated coaches' direct session payments. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.booking.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED'
              AND (p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD OR p.gymReleasedAt IS NOT NULL)
              AND COALESCE(p.gymReleasedAt, p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedSessionPaymentsByGymIdSince(@Param("gymId") Long gymId,
                                                          @Param("since") LocalDateTime since);

    /** A gym's cut of its affiliated coaches' package sales. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.clientPackage.coach.affiliatedGym.id = :gymId AND p.status = 'COMPLETED'
              AND (p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD OR p.gymReleasedAt IS NOT NULL)
              AND COALESCE(p.gymReleasedAt, p.releasedAt, p.paidAt) >= :since
            """)
    List<Payment> findCreditedPackagePaymentsByGymIdSince(@Param("gymId") Long gymId,
                                                          @Param("since") LocalDateTime since);

    /** A gym's own share of its classes — everything not owed to the coach. */
    @Query("""
            SELECT p FROM Payment p
            WHERE p.classRegistration.classSchedule.gym.id = :gymId AND p.status = 'COMPLETED'
              AND (p.settlementStatus <> com.example.fitlink.payment.model.SettlementStatus.HELD OR p.gymReleasedAt IS NOT NULL)
              AND COALESCE(p.gymReleasedAt, p.releasedAt, p.paidAt) >= :since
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
     *  and classes they are staffed onto, while their share has not gone. Every join is LEFT: a payment has only
     *  one of the three sources, and an inner join on any of them drops the
     *  other two. */
    @Query("""
            SELECT p FROM Payment p
            LEFT JOIN p.booking b             LEFT JOIN b.coach bc
            LEFT JOIN p.classRegistration r   LEFT JOIN r.classSchedule s  LEFT JOIN s.coachProfile sc
            LEFT JOIN p.clientPackage cp      LEFT JOIN cp.coach pc
            WHERE p.settlementStatus = com.example.fitlink.payment.model.SettlementStatus.HELD
              AND p.status = com.example.fitlink.payment.model.PaymentStatus.COMPLETED
              AND p.coachReleasedAt IS NULL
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
              AND p.gymReleasedAt IS NULL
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

    /** The booking / class place a payment is for, read as bare ids — so a
     *  caller can lock those first without loading (and caching) the payment
     *  ahead of its own FOR UPDATE read. */
    @Query(value = "SELECT booking_id FROM payments WHERE id = :id", nativeQuery = true)
    Long findBookingIdOf(@Param("id") Long id);

    @Query(value = "SELECT class_registration_id FROM payments WHERE id = :id", nativeQuery = true)
    Long findClassRegistrationIdOf(@Param("id") Long id);
}
