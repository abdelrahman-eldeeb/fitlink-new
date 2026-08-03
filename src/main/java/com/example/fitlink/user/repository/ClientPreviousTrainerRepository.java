package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.ClientPreviousTrainer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClientPreviousTrainerRepository extends JpaRepository<ClientPreviousTrainer, Long> {

    @Query("SELECT t FROM ClientPreviousTrainer t WHERE t.client.id = :clientId ORDER BY t.id")
    List<ClientPreviousTrainer> findByClientId(@Param("clientId") Long clientId);

    void deleteByClientId(Long clientId);
}
