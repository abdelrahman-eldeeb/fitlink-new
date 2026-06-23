package com.example.fitlink.gym.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GymRepository extends JpaRepository<Gym, Long> {

    List<Gym> findByApprovalStatus(ApprovalStatus status);

    // Combines two conditions with AND just by chaining them in the method
    // name: WHERE city = ? AND approval_status = ?
    List<Gym> findByCityAndApprovalStatus(String city, ApprovalStatus status);
}
