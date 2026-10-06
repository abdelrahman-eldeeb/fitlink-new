package com.example.fitlink.gym.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GymRepository extends JpaRepository<Gym, Long> {

    Optional<Gym> findByManagerId(Long managerId);

    /** Backs uq_gyms_registration_number with a readable refusal at sign-up. */
    boolean existsByRegistrationNumber(String registrationNumber);

    List<Gym> findByApprovalStatus(ApprovalStatus status);

    /** The free-text search matches the gym's name, area or city (Explore's
     *  "Search gyms or areas"). City is also an independent filter (AND), not
     *  folded into the free-text search (OR) - see CoachProfileRepository.search for
     *  the same split. classTypeId matches gyms that have at least one
     *  active class of that session type, the same "does this profile
     *  offer X" EXISTS pattern used for coach specialties. Approved and not
     *  suspended only (Discoverability): gym search and the public directory. */
    @Query("""
            SELECT DISTINCT g FROM Gym g
            JOIN g.manager m
            WHERE g.approvalStatus = 'APPROVED'
              AND m.status <> 'SUSPENDED'
              AND (:search = '' OR LOWER(g.businessName) LIKE :namePattern
                   OR LOWER(g.area) LIKE :namePattern OR LOWER(g.city) LIKE :namePattern)
              AND (:cityPattern IS NULL OR LOWER(g.city) LIKE :cityPattern)
              AND (
                :classTypeId IS NULL
                OR EXISTS (
                    SELECT 1 FROM ClassSchedule cs
                    WHERE cs.gym = g AND cs.sessionType.id = :classTypeId AND cs.isActive = true
                )
              )
            """)
    List<Gym> search(
            @Param("search")      String search,
            @Param("namePattern") String namePattern,
            @Param("cityPattern") String cityPattern,
            @Param("classTypeId") Long classTypeId);

    /**
     * Move a balance by a delta, in the database.
     *
     * <p>The balance is a ledger, and {@code balance = balance + :delta}
     * evaluated by Postgres is atomic in a way that read-modify-write in Java
     * can never be. Two settlements for the same gym used to both read the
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
    @Query("UPDATE Gym e SET e.creditBalance = e.creditBalance + :delta WHERE e.id = :id")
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
    @Query("SELECT e FROM Gym e WHERE e.id = :id")
    Optional<Gym> findByIdForUpdate(@Param("id") Long id);
}
