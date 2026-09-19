package com.example.fitlink.qr.repository;

import com.example.fitlink.user.model.User;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

/**
 * The live packages and memberships a suspended coach or gym may still serve at
 * the scanner (owner decisions 2026-09-19 and 2026-09-20) — for
 * SuspendedScannerPolicy.
 *
 * <p>"Live" is one definition, used both to decide whether the scanner is on
 * and whether a given pass may be redeemed on it, so the two can never
 * disagree: paid for (a cash purchase still waiting for its money is a new
 * sale, not an existing package), not run out, and — for a package — with a
 * coach assigned and a session left. The same limits QrCredentialService's
 * {@code subjectSpent} applies to every scan.
 */
public interface SuspendedScannerRepository extends Repository<User, Long> {

    /** Liveness alone; who may serve it is added by each query. */
    String PACKAGE_LIVE = """
            p.paymentConfirmationStatus = com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED
            AND (p.coachAssignmentPending IS NULL OR p.coachAssignmentPending = false)
            AND (p.expiresAt IS NULL OR p.expiresAt > :now)
            AND (p.sessionsRemaining IS NULL OR p.sessionsRemaining > 0)
            """;

    String LIVE_PACKAGE = "p.coach.user.id = :userId AND " + PACKAGE_LIVE;

    /** A package with a coach on the books of the gym this user manages — the
     *  affiliation QrCredentialService already lets that gym scan for. */
    String LIVE_GYM_PACKAGE = "p.coach.affiliatedGym.manager.id = :userId AND " + PACKAGE_LIVE;

    /**
     * A session booked from a paid package, not cancelled or finished, and not
     * yet over. Its own code is what takes the package session, so this is the
     * package being served (owner decision 2026-09-20: a suspended coach's
     * booked package sessions carry on). Whose booking it is — the coach's, or
     * a coach on the gym's books — is added by each query.
     */
    String PACKAGE_BOOKING = """
            b.clientPackage IS NOT NULL
            AND b.status = com.example.fitlink.booking.model.BookingStatus.CONFIRMED
            AND b.clientPackage.paymentConfirmationStatus
                = com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED
            AND b.scheduledEnd > :now
            """;

    String LIVE_MEMBERSHIP = """
            m.gym.manager.id = :userId
            AND m.paymentConfirmationStatus = com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED
            AND m.expiresAt > :now
            """;

    /** How many live packages this coach (by user) is the coach on. */
    @Query("SELECT COUNT(p) FROM ClientPackage p WHERE " + LIVE_PACKAGE)
    long livePackages(@Param("userId") Long coachUserId, @Param("now") LocalDateTime now);

    /** Whether this one package is live and this coach's. */
    @Query("SELECT COUNT(p) FROM ClientPackage p WHERE p.id = :id AND " + LIVE_PACKAGE)
    long livePackage(@Param("userId") Long coachUserId, @Param("id") Long clientPackageId,
                     @Param("now") LocalDateTime now);

    /** How many live packages the coaches on this manager's gym's books have. */
    @Query("SELECT COUNT(p) FROM ClientPackage p WHERE " + LIVE_GYM_PACKAGE)
    long liveGymPackages(@Param("userId") Long managerUserId, @Param("now") LocalDateTime now);

    /** Whether this one package is live and with a coach on this manager's gym's books. */
    @Query("SELECT COUNT(p) FROM ClientPackage p WHERE p.id = :id AND " + LIVE_GYM_PACKAGE)
    long liveGymPackage(@Param("userId") Long managerUserId, @Param("id") Long clientPackageId,
                        @Param("now") LocalDateTime now);

    /** How many package sessions are booked with this coach (by user). */
    @Query("SELECT COUNT(b) FROM Booking b WHERE b.coach.user.id = :userId AND " + PACKAGE_BOOKING)
    long packageBookings(@Param("userId") Long coachUserId, @Param("now") LocalDateTime now);

    /** Whether this one booking is a package session with this coach. */
    @Query("SELECT COUNT(b) FROM Booking b WHERE b.id = :id AND b.coach.user.id = :userId AND "
            + PACKAGE_BOOKING)
    long packageBooking(@Param("userId") Long coachUserId, @Param("id") Long bookingId,
                        @Param("now") LocalDateTime now);

    /** How many package sessions are booked with coaches on this manager's gym's books. */
    @Query("SELECT COUNT(b) FROM Booking b WHERE b.coach.affiliatedGym.manager.id = :userId AND "
            + PACKAGE_BOOKING)
    long gymPackageBookings(@Param("userId") Long managerUserId, @Param("now") LocalDateTime now);

    /** Whether this one booking is a package session with a coach on this manager's gym's books. */
    @Query("SELECT COUNT(b) FROM Booking b WHERE b.id = :id AND b.coach.affiliatedGym.manager.id = :userId AND "
            + PACKAGE_BOOKING)
    long gymPackageBooking(@Param("userId") Long managerUserId, @Param("id") Long bookingId,
                           @Param("now") LocalDateTime now);

    /** How many live memberships the gym this user manages has sold. */
    @Query("SELECT COUNT(m) FROM ClientMembership m WHERE " + LIVE_MEMBERSHIP)
    long liveMemberships(@Param("userId") Long managerUserId, @Param("now") LocalDateTime now);

    /** Whether this one membership is live and at this manager's gym. */
    @Query("SELECT COUNT(m) FROM ClientMembership m WHERE m.id = :id AND " + LIVE_MEMBERSHIP)
    long liveMembership(@Param("userId") Long managerUserId, @Param("id") Long clientMembershipId,
                        @Param("now") LocalDateTime now);
}
