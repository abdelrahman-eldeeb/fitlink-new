package com.example.fitlink.common.idempotency;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    /** The row a losing INSERT collided with. */
    @Query("SELECT k FROM IdempotencyKey k WHERE k.userId = :userId AND k.idempotencyKey = :key")
    Optional<IdempotencyKey> findByUserAndKey(@Param("userId") Long userId, @Param("key") String key);
}
