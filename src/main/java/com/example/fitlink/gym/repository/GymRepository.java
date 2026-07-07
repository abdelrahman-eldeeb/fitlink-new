package com.example.fitlink.gym.repository;

import com.example.fitlink.common.model.ApprovalStatus;
import com.example.fitlink.gym.model.Gym;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GymRepository extends JpaRepository<Gym, Long> {

    Optional<Gym> findByManagerId(Long managerId);

    List<Gym> findByApprovalStatus(ApprovalStatus status);

    @Query("""
            SELECT g FROM Gym g
            WHERE g.approvalStatus = 'APPROVED'
              AND (
                :search = ''
                OR LOWER(g.businessName) LIKE :pattern
                OR LOWER(g.city)         LIKE :pattern
              )
            ORDER BY g.businessName ASC
            """)
    List<Gym> search(
            @Param("search")  String search,
            @Param("pattern") String pattern);
}
