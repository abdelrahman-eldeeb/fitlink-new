package com.example.fitlink.qr.repository;

import com.example.fitlink.user.model.User;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

/**
 * The live packages and memberships a suspended coach or gym may still serve at
 * the scanner (owner decision 2026-09-19) — for SuspendedScannerPolicy.
 *
 * <p>"Live" is one definition, used both to decide whether the scanner is on
 * and whether a given pass may be redeemed on it, so the two can never
 * disagree: paid for (a cash purchase still waiting for its money is a new
 * sale, not an existing package), not run out, and — for a package — with a
 * coach assigned and a session left. The same limits QrCredentialService's
 * {@code subjectSpent} applies to every scan.
 */
public interface SuspendedScannerRepository extends Repository<User, Long> {

    String LIVE_PACKAGE = """
            p.coach.user.id = :userId
            AND p.paymentConfirmationStatus = com.example.fitlink.common.model.PaymentConfirmationStatus.CONFIRMED
            AND (p.coachAssignmentPending IS NULL OR p.coachAssignmentPending = false)
            AND (p.expiresAt IS NULL OR p.expiresAt > :now)
            AND (p.sessionsRemaining IS NULL OR p.sessionsRemaining > 0)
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

    /** How many live memberships the gym this user manages has sold. */
    @Query("SELECT COUNT(m) FROM ClientMembership m WHERE " + LIVE_MEMBERSHIP)
    long liveMemberships(@Param("userId") Long managerUserId, @Param("now") LocalDateTime now);

    /** Whether this one membership is live and at this manager's gym. */
    @Query("SELECT COUNT(m) FROM ClientMembership m WHERE m.id = :id AND " + LIVE_MEMBERSHIP)
    long liveMembership(@Param("userId") Long managerUserId, @Param("id") Long clientMembershipId,
                        @Param("now") LocalDateTime now);
}
