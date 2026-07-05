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

    /**
     * Case-insensitive partial match on gym name OR city.
     * Blank search returns all approved gyms.
     */
    @Query("""
            SELECT g FROM Gym g
            WHERE g.approvalStatus = 'APPROVED'
              AND (
                :search IS NULL OR :search = ''
                OR LOWER(g.businessName) LIKE LOWER(CONCAT('%', :search, '%'))
                OR LOWER(g.city)         LIKE LOWER(CONCAT('%', :search, '%'))
              )
            ORDER BY g.businessName ASC
            """)
    List<Gym> search(@Param("search") String search);
}
