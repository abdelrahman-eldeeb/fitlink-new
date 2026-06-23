package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.ClientProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ClientProfileRepository extends JpaRepository<ClientProfile, Long> {

    // ClientProfile's field is called "user" (a User object), so
    // findByUserId resolves to "WHERE user_id = ?" - Spring is smart enough
    // to know "UserId" means "the id of the user field," not a literal
    // column called "user_id" on this entity (even though that IS the
    // actual column name underneath, via the @JoinColumn).
    Optional<ClientProfile> findByUserId(Long userId);
}
