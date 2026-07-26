package com.example.fitlink.membership.repository;

import com.example.fitlink.membership.model.ClientMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClientMembershipRepository extends JpaRepository<ClientMembership, Long> {

    @Query("SELECT m FROM ClientMembership m WHERE m.client.id = :clientId ORDER BY m.purchasedAt DESC")
    List<ClientMembership> findByClientId(@Param("clientId") Long clientId);

    @Query("SELECT m FROM ClientMembership m WHERE m.gym.id = :gymId ORDER BY m.purchasedAt DESC")
    List<ClientMembership> findByGymId(@Param("gymId") Long gymId);

    @Query("SELECT m FROM ClientMembership m WHERE m.client.id = :clientId AND m.gym.id = :gymId")
    List<ClientMembership> findByClientIdAndGymId(@Param("clientId") Long clientId, @Param("gymId") Long gymId);
}
