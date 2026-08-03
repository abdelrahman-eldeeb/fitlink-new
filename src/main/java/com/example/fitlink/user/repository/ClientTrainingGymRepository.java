package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.ClientTrainingGym;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ClientTrainingGymRepository extends JpaRepository<ClientTrainingGym, Long> {

    @Query("SELECT g FROM ClientTrainingGym g WHERE g.client.id = :clientId ORDER BY g.id")
    List<ClientTrainingGym> findByClientId(@Param("clientId") Long clientId);

    void deleteByClientId(Long clientId);
}
