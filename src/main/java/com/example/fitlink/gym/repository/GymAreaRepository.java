package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymArea;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface GymAreaRepository extends JpaRepository<GymArea, Long> {

    List<GymArea> findByGymIdOrderByOrderIndexAscIdAsc(Long gymId);

    int countByGymId(Long gymId);

    /** The highest order index in use, so a new area goes last even after deletes. */
    @Query("SELECT COALESCE(MAX(a.orderIndex), -1) FROM GymArea a WHERE a.gym.id = :gymId")
    int maxOrderIndex(@Param("gymId") Long gymId);
}
