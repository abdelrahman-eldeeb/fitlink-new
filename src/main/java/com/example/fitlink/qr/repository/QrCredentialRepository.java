package com.example.fitlink.qr.repository;

import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QrCredentialRepository extends JpaRepository<QrCredential, Long> {

    /** The verification path. Lookup is by hash and nothing else — there is no
     *  query anywhere that takes a raw token. */
    Optional<QrCredential> findByTokenHash(String tokenHash);

    Optional<QrCredential> findByPublicId(UUID publicId);

    /** Hibernate 6 needs explicit JPQL to traverse a @ManyToOne — see the
     *  project notes; derived queries across an association fail here. */
    @Query("SELECT q FROM QrCredential q WHERE q.subject.id = :userId ORDER BY q.createdAt DESC")
    List<QrCredential> findBySubjectUserId(@Param("userId") Long userId);

    @Query("SELECT q FROM QrCredential q WHERE q.booking.id = :bookingId AND q.status = 'ACTIVE'")
    Optional<QrCredential> findActiveByBookingId(@Param("bookingId") Long bookingId);

    @Query("SELECT q FROM QrCredential q WHERE q.classRegistration.id = :id AND q.status = 'ACTIVE'")
    Optional<QrCredential> findActiveByClassRegistrationId(@Param("id") Long id);

    @Query("SELECT q FROM QrCredential q WHERE q.clientPackage.id = :id AND q.status = 'ACTIVE'")
    Optional<QrCredential> findActiveByClientPackageId(@Param("id") Long id);

    /** Whether this booking's session code has been scanned — which, since
     *  2026-09-12, is what took its package session. */
    @Query("SELECT COUNT(q) > 0 FROM QrCredential q WHERE q.booking.id = :bookingId AND q.status = 'USED'")
    boolean existsUsedByBookingId(@Param("bookingId") Long bookingId);

    @Query("SELECT q FROM QrCredential q WHERE q.clientMembership.id = :id AND q.status = 'ACTIVE'")
    Optional<QrCredential> findActiveByClientMembershipId(@Param("id") Long id);

    // ── scan evidence for the admin payout queue ────────────────────────────
    // USED is only ever written by a successful in-app scan (QrCredentialService
    // .consume), so these are "has this been scanned", earliest first.

    @Query("SELECT q FROM QrCredential q WHERE q.booking.id = :id AND q.status = 'USED' ORDER BY q.usedAt")
    List<QrCredential> findUsedByBookingId(@Param("id") Long id);

    @Query("SELECT q FROM QrCredential q WHERE q.classRegistration.id = :id AND q.status = 'USED' ORDER BY q.usedAt")
    List<QrCredential> findUsedByClassRegistrationId(@Param("id") Long id);

    @Query("SELECT q FROM QrCredential q WHERE q.clientPackage.id = :id AND q.status = 'USED' ORDER BY q.usedAt")
    List<QrCredential> findUsedByClientPackageId(@Param("id") Long id);

    @Query("SELECT q FROM QrCredential q WHERE q.clientMembership.id = :id AND q.status = 'USED' ORDER BY q.usedAt")
    List<QrCredential> findUsedByClientMembershipId(@Param("id") Long id);

    /** How many visits a package pass has had — 1 means this scan is the first. */
    @Query("SELECT COUNT(q) FROM QrCredential q WHERE q.clientPackage.id = :id AND q.status = 'USED'")
    long countUsedByClientPackageId(@Param("id") Long id);

    @Query("SELECT COUNT(q) FROM QrCredential q WHERE q.clientMembership.id = :id AND q.status = 'USED'")
    long countUsedByClientMembershipId(@Param("id") Long id);

    /** The admin queue. Status is a stored value but "expired" is not, so the
     *  filter takes the clock as a parameter rather than trusting a flag. */
    @Query("""
            SELECT q FROM QrCredential q
            WHERE (:status IS NULL OR q.status = :status)
              AND (:liveOnly = false OR (q.status = 'ACTIVE' AND q.expiresAt > :now))
            ORDER BY q.createdAt DESC
            """)
    List<QrCredential> search(@Param("status") QrStatus status,
                              @Param("liveOnly") boolean liveOnly,
                              @Param("now") LocalDateTime now,
                              Pageable pageable);

    @Query("SELECT COUNT(q) FROM QrCredential q WHERE q.status = 'ACTIVE' AND q.expiresAt > :now")
    long countLive(@Param("now") LocalDateTime now);

    @Query("SELECT COUNT(q) FROM QrCredential q WHERE q.status = :status")
    long countByStatus(@Param("status") QrStatus status);

    /**
     * Housekeeping — see {@code QrCredentialSweeper} for what is kept and why.
     *
     * <p>Only codes nothing can honour again go: REVOKED, or ACTIVE and long
     * past expiry. USED rows stay, because they record what a package session
     * was taken on ({@link #existsUsedByBookingId} and
     * {@code BookingRepository.countConfirmedByClientPackageId} both read
     * them). So does any row a scan event points at or a regenerated code was
     * rotated from — both are foreign keys, and both are the audit trail.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM QrCredential q
            WHERE ((q.status = 'REVOKED' AND COALESCE(q.revokedAt, q.expiresAt) < :cutoff)
                OR (q.status = 'ACTIVE' AND q.expiresAt < :cutoff))
              AND NOT EXISTS (SELECT e.id FROM QrScanEvent e WHERE e.credential.id = q.id)
              AND NOT EXISTS (SELECT r.id FROM QrCredential r WHERE r.rotatedFrom.id = q.id)
            """)
    int deleteDeadBefore(@Param("cutoff") LocalDateTime cutoff);
}
