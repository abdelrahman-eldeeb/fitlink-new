package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * JpaRepository<User, Long> already gives us save(), findById(), findAll(),
 * deleteById(), etc. for free - we only declare the EXTRA query methods we
 * actually need beyond those basics. Spring generates the SQL for each one
 * just from the method name (see ARCHITECTURE.md "Derived queries").
 */
public interface UserRepository extends JpaRepository<User, Long> {

    // Same WHERE clause as findByEmail would be, but returns a boolean
    // instead of loading the whole entity - cheaper when you only need a
    // yes/no check (used before registering a new account, to reject
    // duplicate emails).
    boolean existsByEmail(String email);
}
