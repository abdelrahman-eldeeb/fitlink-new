package com.example.fitlink.qr.repository;

import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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

    @Query("SELECT q FROM QrCredential q WHERE q.clientMembership.id = :id AND q.status = 'ACTIVE'")
    Optional<QrCredential> findActiveByClientMembershipId(@Param("id") Long id);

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
}
