package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;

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

    // Needed for password-based login - email is the lookup key when
    // there's no googleId to go on.
    Optional<User> findByEmail(String email);

    // Same WHERE clause as findByEmail would be, but returns a boolean
    // instead of loading the whole entity - cheaper when you only need a
    // yes/no check (used before registering a new account, to reject
    // duplicate emails).
    boolean existsByEmail(String email);

    // Ensures no two accounts share the same Egyptian mobile number.
    boolean existsByPhoneNumber(String phoneNumber);

    /** US-35a — temporary suspensions whose clock has run out. */
    List<User> findByStatusAndSuspendedUntilBefore(UserStatus status, LocalDateTime cutoff);
}
