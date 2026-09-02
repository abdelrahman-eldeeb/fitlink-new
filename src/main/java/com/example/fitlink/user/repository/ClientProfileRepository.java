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
}
