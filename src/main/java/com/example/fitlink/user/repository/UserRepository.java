package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * JpaRepository<User, Long> already gives us save(), findById(), findAll(),
 * deleteById(), etc. for free - we only declare the EXTRA query methods we
 * actually need beyond those basics. Spring generates the SQL for each one
 * just from the method name (see ARCHITECTURE.md "Derived queries").
 */
public interface UserRepository extends JpaRepository<User, Long> {

    // findBy + GoogleId -> WHERE google_id = ?. Used by AuthService.login() -
    // a returning user's Google OAuth token resolves to this same id every
    // time, so this is how we recognize "this person already has an account."
    Optional<User> findByGoogleId(String googleId);

    /**
     * Needed for password-based login — email is the lookup key when there's
     * no googleId to go on.
     *
     * <p>Case- and whitespace-insensitive on purpose. The derived
     * {@code findByEmail} this replaces compiled to {@code WHERE email = ?},
     * and Postgres compares varchar exactly: an account stored as
     * {@code ali@x.com} did not match {@code Ali@x.com}. Since nothing
     * normalises the address on its way in — the login form posts the field
     * verbatim, and a phone keyboard capitalises the first letter by itself —
     * a correct password typed against a correctly-remembered address came
     * back as "Incorrect email or password." Nobody could tell that from a
     * genuinely wrong password, because the message is deliberately identical.
     *
     * <p>LoginRateLimiter already assumed this reading, lower-casing
     * its bucket key so one account cannot get two allowances. The lookup and
     * the throttle now agree on what counts as the same account.
     */
    @Query("SELECT u FROM User u WHERE LOWER(u.email) = LOWER(TRIM(:email))")
    Optional<User> findByEmail(@Param("email") String email);

    /**
     * Same WHERE clause as findByEmail, returning a boolean instead of loading
     * the whole entity — cheaper when you only need a yes/no check (used
     * before registering a new account, to reject duplicate emails).
     *
     * <p>It has to match findByEmail's notion of equality or the two disagree
     * in a way that costs an account: an exact-match check would let
     * {@code Ali@x.com} register alongside an existing {@code ali@x.com}, and
     * a case-insensitive login would then find two rows for one address.
     */
    @Query("SELECT COUNT(u) > 0 FROM User u WHERE LOWER(u.email) = LOWER(TRIM(:email))")
    boolean existsByEmail(@Param("email") String email);

    // Ensures no two accounts share the same Egyptian mobile number.
    boolean existsByPhoneNumber(String phoneNumber);

    /** US-35a — temporary suspensions whose clock has run out. */
    List<User> findByStatusAndSuspendedUntilBefore(UserStatus status, LocalDateTime cutoff);
}
