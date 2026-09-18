package com.example.fitlink.user.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.user.model.CoachProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CoachProfileRepository extends JpaRepository<CoachProfile, Long> {

    Optional<CoachProfile> findByUserId(Long userId);

    List<CoachProfile> findByApprovalStatus(ApprovalStatus status);

    List<CoachProfile> findByAffiliatedGymId(Long gymId);

    /** US-58b — coaches auto-flagged after crossing the cancellation-strike threshold. */
    List<CoachProfile> findByFlaggedForReviewTrue();

    /**
     * Case-insensitive match: name is prefix-only (so typing "o" finds
     * "Omar" but not "Mohamed" - live-search-as-you-type needs this to
     * stay tight). City is now an independent Refine filter (AND), not
     * folded into the free-text search (OR) - so searching a coach's name
     * doesn't accidentally also match on their city, and vice versa.
     * Patterns must be pre-built with % wildcards, e.g. "omar%" / "%cairo%".
     * Passing the pattern from Java (not inside JPQL CONCAT) avoids
     * Hibernate 6 issues with LOWER(CONCAT(...)) in LIKE expressions.
     * Explicit JOIN on user avoids implicit path traversal bugs in LIKE.
     * Approved and not suspended only (Discoverability) — this is every
     * client's coach search, and recommendations run on it too.
     */
    @Query("""
            SELECT DISTINCT c FROM CoachProfile c
            JOIN c.user u
            WHERE c.approvalStatus = 'APPROVED'
              AND u.status <> 'SUSPENDED'
              AND (:search = '' OR LOWER(u.fullName) LIKE :namePattern)
              AND (:cityPattern IS NULL OR LOWER(c.city) LIKE :cityPattern)
              AND (
                :specialtyId IS NULL
                OR EXISTS (SELECT 1 FROM c.specialties s WHERE s.id = :specialtyId)
              )
              AND (:onlineOnly = false OR c.offersOnline = true)
            """)
    List<CoachProfile> search(
            @Param("search")      String  search,
            @Param("namePattern") String  namePattern,
            @Param("cityPattern") String  cityPattern,
            @Param("specialtyId") Long    specialtyId,
            @Param("onlineOnly")  boolean onlineOnly);

    /**
     * Move a balance by a delta, in the database.
     *
     * <p>The balance is a ledger, and {@code balance = balance + :delta}
     * evaluated by Postgres is atomic in a way that read-modify-write in Java
     * can never be. Two settlements for the same coach used to both read the
     * same starting figure and one credit was silently lost — see
     * {@code BalanceLostUpdateIT}, which reproduces it as 200.00 where 400.00
     * was owed.
     *
     * <p>This is the same guarantee {@code PlatformAccountRepository.lockSingleton}
     * gives the platform's balance, taken a different way: the UPDATE holds the
     * row's write lock for the rest of the transaction, so concurrent movers
     * queue, but it acquires that lock late and only on the row it is changing,
     * which leaves far less deadlock surface than locking up front.
     *
     * <p><b>The in-memory entity is stale afterwards.</b> Callers must go
     * through {@code EarningsCreditService}, which refreshes it — a stale entity
     * that is later dirtied on any other field would flush the old balance
     * straight back over this update, because nothing here is
     * {@code @DynamicUpdate}.
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE CoachProfile e SET e.creditBalance = e.creditBalance + :delta WHERE e.id = :id")
    int addToCreditBalance(@Param("id") Long id, @Param("delta") java.math.BigDecimal delta);

    /**
     * The row, locked, for a read-modify-write that depends on the old value.
     *
     * <p>{@code addToCreditBalance} covers a plain delta, but "pay off what is
     * owed" and "redeem everything" compute the new balance FROM the current
     * one, and a delta cannot express that. Two concurrent redemptions each read
     * the full balance and each pay it out. Take this before the read.
     *
     * <p>Must be the FIRST touch of the entity in the transaction: a
     * {@code FOR UPDATE} on a row the persistence context is already holding
     * takes the lock but hands back the cached copy, so the balance read would
     * still be the stale one.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM CoachProfile e WHERE e.id = :id")
    Optional<CoachProfile> findByIdForUpdate(@Param("id") Long id);
}
