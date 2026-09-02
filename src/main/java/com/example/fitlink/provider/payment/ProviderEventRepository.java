package com.example.fitlink.provider.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProviderEventRepository extends JpaRepository<ProviderEvent, Long> {

    @Query("SELECT e FROM ProviderEvent e WHERE e.provider = :provider AND e.eventId = :eventId")
    Optional<ProviderEvent> findByProviderAndEventId(@Param("provider") String provider,
                                                     @Param("eventId") String eventId);
}
