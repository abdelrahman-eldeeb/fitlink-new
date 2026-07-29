package com.example.fitlink.gym.repository;

import com.example.fitlink.gym.model.GymArea;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GymAreaRepository extends JpaRepository<GymArea, Long> {

    List<GymArea> findByGymIdOrderByOrderIndexAscIdAsc(Long gymId);

    int countByGymId(Long gymId);
}
