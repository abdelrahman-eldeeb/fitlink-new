package com.example.fitlink.gym.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GymRepository extends JpaRepository<Gym, Long> {

    Optional<Gym> findByManagerId(Long managerId);

    boolean existsByRegistrationNumber(String registrationNumber);

    List<Gym> findByApprovalStatus(ApprovalStatus status);

    List<Gym> findByCityAndApprovalStatus(String city, ApprovalStatus status);
}
