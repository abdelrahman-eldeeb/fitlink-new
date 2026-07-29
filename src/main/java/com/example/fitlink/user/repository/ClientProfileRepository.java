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
