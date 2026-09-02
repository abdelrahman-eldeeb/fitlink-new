package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.ClientProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ClientProfileRepository extends JpaRepository<ClientProfile, Long> {

    // ClientProfile's field is called "user" (a User object), so
    // findByUserId resolves to "WHERE user_id = ?" - Spring is smart enough
    // to know "UserId" means "the id of the user field," not a literal
    // column called "user_id" on this entity (even though that IS the
    // actual column name underneath, via the @JoinColumn).
    Optional<ClientProfile> findByUserId(Long userId);

    /**
     * The client, with their row locked for the rest of the transaction.
     *
     * <p>Not for reading the profile — for serialising a client's purchases.
     * Every "you already have one of these" rule is scoped to one client:
     * one active package per coach, one active package-or-membership per gym.
     * Each is a count-then-insert, and unlike a class registration — which
     * {@code uq_class_registrations} refuses outright — <b>there is no unique
     * constraint on {@code client_packages} or {@code client_memberships}</b>,
     * and none could express these rules anyway: "active" depends on expiry, on
     * sessions remaining, and on how many bookings have been made against the
     * package. That is a query, not a predicate a partial index can hold.
     *
     * <p>So the client's own row is the lock. A double-tapped Buy button, or a
     * retried request, or a package and a membership at the same gym bought
     * together, all queue behind it and the loser re-runs the rule after the
     * winner has committed — by which point the rule says no.
     *
     * <p>The client row is the right thing to lock because it is what every one
     * of these rules is about, and locking it costs nothing to anybody else:
     * two different clients buying at the same instant never touch.
     *
     * <p>Take it <b>before</b> the rule check and hold it to commit.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ClientProfile c WHERE c.id = :id")
    Optional<ClientProfile> findByIdForUpdate(@Param("id") Long id);

    Optional<ClientProfile> findByReferralCode(String referralCode);

    /** Coach discovery — prefix match on name, same pattern as
     *  CoachProfileRepository.search(). Gender is an optional Refine filter. */
    @Query("""
            SELECT c FROM ClientProfile c
            JOIN c.user u
            WHERE (:search = '' OR LOWER(u.fullName) LIKE :namePattern)
              AND (:gender IS NULL OR c.gender = :gender)
            """)
    List<ClientProfile> search(@Param("search") String search, @Param("namePattern") String namePattern,
            @Param("gender") String gender);

    /**
     * Move a balance by a delta, in the database.
     *
     * <p>The balance is a ledger, and {@code balance = balance + :delta}
     * evaluated by Postgres is atomic in a way that read-modify-write in Java
     * can never be. Two settlements for the same client used to both read the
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
    @Query("UPDATE ClientProfile e SET e.creditBalance = e.creditBalance + :delta WHERE e.id = :id")
    int addToCreditBalance(@Param("id") Long id, @Param("delta") java.math.BigDecimal delta);

    /**
     * The same primitive for loyalty points.
     *
     * <p>Points are not money but they buy real perks, so the race is the same
     * one and so is the answer. {@code LoyaltyPointsServiceImpl.award} used to
     * read the total and write it back, which loses an award when two land at
     * once — a client completing a session and entering the gym in the same
     * moment is not a stretch.
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE ClientProfile c SET c.loyaltyPoints = c.loyaltyPoints + :delta WHERE c.id = :id")
    int addToLoyaltyPoints(@Param("id") Long id, @Param("delta") int delta);
}
